/*
 * Copyright 2024 HM Revenue & Customs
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

import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito
import testdata.notifications.NotificationTestData.notificationUnparsed
import uk.gov.hmrc.exports.base.UnitSpec
import uk.gov.hmrc.exports.models.declaration.notifications.UnparsedNotification
import org.mockito.ArgumentMatchers.eq as eqTo
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.{Future, Promise}
import org.mockito.Mockito._

class NotificationReceiptActionsExecutorSpec extends UnitSpec {

  private val parseAndSaveAction: ParseAndSaveAction = mock[ParseAndSaveAction]
  private val sendEmailForDmsDocAction: SendEmailForDmsNotificationsAction = mock[SendEmailForDmsNotificationsAction]

  private val notificationReceiptActionsExecutor = new NotificationReceiptActionsExecutor(parseAndSaveAction, sendEmailForDmsDocAction)

  override def beforeEach(): Unit = {
    super.beforeEach()

    reset(parseAndSaveAction, sendEmailForDmsDocAction)
  }

  override def afterEach(): Unit = {
    reset(parseAndSaveAction, sendEmailForDmsDocAction)
    super.afterEach()
  }

  "NotificationReceiptActionsExecutor on executeActions" when {

    "all actions work correctly" should {

      "call actions in order" in {
        when(parseAndSaveAction.execute(any[UnparsedNotification])).thenReturn(Future.successful((): Unit))
        when(sendEmailForDmsDocAction.execute(any[String])).thenReturn(Future.successful((): Unit))

        notificationReceiptActionsExecutor.executeActions(notificationUnparsed).futureValue

        val inOrder = Mockito.inOrder(parseAndSaveAction, sendEmailForDmsDocAction)
        inOrder.verify(parseAndSaveAction).execute(eqTo(notificationUnparsed))
        inOrder.verify(sendEmailForDmsDocAction).execute(eqTo(notificationUnparsed.actionId))
      }
    }

    "email queuing has not completed" should {

      "wait before reporting successful processing" in {
        val queued = Promise[Unit]()
        val started = Promise[Unit]()
        when(parseAndSaveAction.execute(any[UnparsedNotification])).thenReturn(Future.successful(()))
        when(sendEmailForDmsDocAction.execute(any[String])).thenAnswer { (_: org.mockito.invocation.InvocationOnMock) =>
          started.success(())
          queued.future
        }

        val result = notificationReceiptActionsExecutor.executeActions(notificationUnparsed)
        started.future.futureValue
        result.isCompleted mustBe false

        queued.success(())
        result.futureValue mustBe unit
      }
    }

    "email queuing returns a failed Future" should {

      "propagate the failure to the notification runner" in {
        val exception = new RuntimeException("Email queue insertion failed")
        when(parseAndSaveAction.execute(any[UnparsedNotification])).thenReturn(Future.successful(()))
        when(sendEmailForDmsDocAction.execute(any[String])).thenReturn(Future.failed(exception))

        notificationReceiptActionsExecutor.executeActions(notificationUnparsed).failed.futureValue mustBe exception
      }
    }

    "ParseAndSaveAction returns failed Future" should {

      "not call SendEmailForDmsDocAction" in {
        val testException = new RuntimeException("Test exception message")
        when(parseAndSaveAction.execute(any[UnparsedNotification])).thenReturn(Future.failed(testException))

        notificationReceiptActionsExecutor.executeActions(notificationUnparsed)

        verifyNoInteractions(sendEmailForDmsDocAction)
      }
    }
  }
}
