/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.exports.services.notifications.receiptactions

import org.bson.types.ObjectId
import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.{reset, verify, when}
import testdata.ExportsTestData.actionId
import testdata.WorkItemTestData.buildTestWorkItem
import testdata.notifications.NotificationTestData.notification
import uk.gov.hmrc.exports.base.UnitSpec
import uk.gov.hmrc.exports.config.AppConfig
import uk.gov.hmrc.exports.models.declaration.notifications.ParsedNotification
import uk.gov.hmrc.exports.models.declaration.submissions.SubmissionStatus.{ADDITIONAL_DOCUMENTS_REQUIRED, DETAINED, GOODS_DESTROYED, GOODS_SEIZED}
import uk.gov.hmrc.exports.models.emails.SendEmailDetails
import uk.gov.hmrc.exports.repositories.{ParsedNotificationRepository, SendEmailWorkItemRepository}
import uk.gov.hmrc.mongo.workitem.ProcessingStatus.ToDo
import uk.gov.hmrc.mongo.workitem.{ProcessingStatus, WorkItem}

import java.time.Instant
import scala.concurrent.{ExecutionContext, Future, Promise}

class SendEmailForDmsNotificationsActionSpec extends UnitSpec {

  private val notificationRepository = mock[ParsedNotificationRepository]
  private val emailRepository = mock[SendEmailWorkItemRepository]
  private val appConfig = mock[AppConfig]
  private val action = new SendEmailForDmsNotificationsAction(notificationRepository, emailRepository, appConfig)(ExecutionContext.parasitic)

  private def emailDetailsFor(notification: ParsedNotification): SendEmailDetails =
    SendEmailDetails(notificationId = notification._id, mrn = notification.details.mrn, actionId = notification.actionId)

  private def workItemFor(notification: ParsedNotification): WorkItem[SendEmailDetails] =
    buildTestWorkItem(ToDo, item = emailDetailsFor(notification))

  private def queueResultFor(notification: ParsedNotification, result: Future[WorkItem[SendEmailDetails]]): Unit =
    when(emailRepository.pushNew(eqTo(emailDetailsFor(notification)), any[Instant], any[SendEmailDetails => ProcessingStatus]()))
      .thenReturn(result)

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(notificationRepository, emailRepository, appConfig)
    when(appConfig.isSeizedAndDestroyedEnabled).thenReturn(true)
  }

  "SendEmailForDmsNotificationsAction.execute" should {

    List(ADDITIONAL_DOCUMENTS_REQUIRED, DETAINED, GOODS_SEIZED, GOODS_DESTROYED).foreach { status =>
      s"wait for the $status email to be successfully queued" in {
        val testNotification = notification.copy(details = notification.details.copy(status = status))
        val queued = Promise[WorkItem[SendEmailDetails]]()
        when(notificationRepository.findAll(any[String], any[String])).thenReturn(Future.successful(Seq(testNotification)))
        queueResultFor(testNotification, queued.future)

        val result = action.execute(actionId)

        verify(emailRepository).pushNew(eqTo(emailDetailsFor(testNotification)), any[Instant], any[SendEmailDetails => ProcessingStatus]())
        result.isCompleted mustBe false

        queued.success(workItemFor(testNotification))
        result.futureValue mustBe unit
      }

      s"propagate an asynchronous failure when queuing the $status email" in {
        val testNotification = notification.copy(details = notification.details.copy(status = status))
        val queued = Promise[WorkItem[SendEmailDetails]]()
        val exception = new RuntimeException("Email queue insertion failed")
        when(notificationRepository.findAll(any[String], any[String])).thenReturn(Future.successful(Seq(testNotification)))
        queueResultFor(testNotification, queued.future)

        val result = action.execute(actionId)
        queued.failure(exception)

        result.failed.futureValue mustBe exception
      }
    }

    "wait for all required emails when queue operations finish out of order" in {
      val first = notification.copy(details = notification.details.copy(status = ADDITIONAL_DOCUMENTS_REQUIRED))
      val second = notification.copy(_id = ObjectId.get, details = notification.details.copy(status = DETAINED))
      val firstQueued = Promise[WorkItem[SendEmailDetails]]()
      val secondQueued = Promise[WorkItem[SendEmailDetails]]()
      when(notificationRepository.findAll(any[String], any[String])).thenReturn(Future.successful(Seq(first, notification, second)))
      queueResultFor(first, firstQueued.future)
      queueResultFor(second, secondQueued.future)

      val result = action.execute(actionId)

      secondQueued.success(workItemFor(second))
      result.isCompleted mustBe false
      firstQueued.success(workItemFor(first))

      result.futureValue mustBe unit
    }

    "propagate a queue failure after another email was successfully queued" in {
      val first = notification.copy(details = notification.details.copy(status = ADDITIONAL_DOCUMENTS_REQUIRED))
      val second = notification.copy(_id = ObjectId.get, details = notification.details.copy(status = DETAINED))
      val secondQueued = Promise[WorkItem[SendEmailDetails]]()
      val exception = new RuntimeException("Second email queue insertion failed")
      when(notificationRepository.findAll(any[String], any[String])).thenReturn(Future.successful(Seq(first, second)))
      queueResultFor(first, Future.successful(workItemFor(first)))
      queueResultFor(second, secondQueued.future)

      val result = action.execute(actionId)
      secondQueued.failure(exception)

      result.failed.futureValue mustBe exception
    }
  }
}
