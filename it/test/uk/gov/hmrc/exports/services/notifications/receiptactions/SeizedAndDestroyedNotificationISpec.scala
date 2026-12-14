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

import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import testdata.ExportsTestData.{actionId, eori, mrn}
import testdata.SubmissionTestData.submission
import testdata.notifications.ExampleXmlAndNotificationDetailsPair.exampleSeizedOrDestroyedNotification
import uk.gov.hmrc.exports.base.{IntegrationTestSpec, TestModule}
import uk.gov.hmrc.exports.config.AppConfig
import uk.gov.hmrc.exports.models.FetchSubmissionPageData
import uk.gov.hmrc.exports.models.declaration.notifications.UnparsedNotification
import uk.gov.hmrc.exports.models.declaration.submissions.EnhancedStatus.{EnhancedStatus, GOODS_DESTROYED, GOODS_SEIZED, UNKNOWN}
import uk.gov.hmrc.exports.models.declaration.submissions.StatusGroup.{SeizedOrDestroyedStatuses, SubmittedStatuses}
import uk.gov.hmrc.exports.models.declaration.submissions.{Submission, SubmissionStatus}
import uk.gov.hmrc.exports.repositories.{ParsedNotificationRepository, SubmissionRepository}
import uk.gov.hmrc.exports.services.notifications.NotificationFactory

trait SeizedAndDestroyedNotificationISpecBase extends IntegrationTestSpec {

  def featureEnabled: Boolean

  override implicit lazy val app: Application =
    GuiceApplicationBuilder(overrides = Seq(TestModule.asGuiceableModule))
      .configure(configurationMap + ("features.seizedAndDestroyed" -> featureEnabled))
      .build()

  protected lazy val notificationFactory: NotificationFactory = instanceOf[NotificationFactory]
  protected lazy val notificationRepository: ParsedNotificationRepository = instanceOf[ParsedNotificationRepository]
  protected lazy val submissionRepository: SubmissionRepository = instanceOf[SubmissionRepository]
  protected lazy val parseAndSaveAction: ParseAndSaveAction = instanceOf[ParseAndSaveAction]

  protected val pageData = FetchSubmissionPageData(List.empty, reverse = false, limit = 10)

  override def beforeEach(): Unit = {
    super.beforeEach()
    notificationRepository.removeAll.futureValue
    submissionRepository.removeAll.futureValue
  }

  protected def unparsedNotification(functionCode: String): UnparsedNotification = {
    val xml = exampleSeizedOrDestroyedNotification(mrn, functionCode, SubmissionStatus.UNKNOWN).asXml
    UnparsedNotification(actionId = actionId, payload = xml.toString)
  }

  protected def receive(functionCode: String): Submission = {
    submissionRepository.insertOne(submission).futureValue.isRight mustBe true

    val parsed = notificationFactory.buildNotifications(unparsedNotification(functionCode))
    parsed.size mustBe 1

    val (submissions, _) = parseAndSaveAction.save(parsed).futureValue
    submissions.size mustBe 1
    submissions.head
  }

  protected def assertStoredStatus(expected: EnhancedStatus): Unit = {
    val stored = submissionRepository.findById(eori, submission.uuid).futureValue.value
    stored.latestEnhancedStatus mustBe expected
    stored.actions.head.notifications.value.head.enhancedStatus mustBe expected
  }
}

class SeizedAndDestroyedNotificationEnabledISpec extends SeizedAndDestroyedNotificationISpecBase {

  override val featureEnabled: Boolean = true

  "AppConfig" should {
    "have the seizedAndDestroyed feature enabled" in {
      instanceOf[AppConfig].isSeizedAndDestroyedEnabled mustBe true
    }
  }

  List(("19", "DMSSEZ", SubmissionStatus.GOODS_SEIZED, GOODS_SEIZED), ("20", "DMSDTY", SubmissionStatus.GOODS_DESTROYED, GOODS_DESTROYED)).foreach {
    case (functionCode, dmsName, submissionStatus, enhancedStatus) =>
      s"receiving a $dmsName notification (function code $functionCode) with the feature enabled" should {

        s"parse it as $submissionStatus" in {
          val parsed = notificationFactory.buildNotifications(unparsedNotification(functionCode))
          parsed.map(_.details.status) mustBe Seq(submissionStatus)
          parsed.head.details.mrn mustBe mrn
        }

        s"update the Submission's latestEnhancedStatus to $enhancedStatus and persist the notification" in {
          val updated = receive(functionCode)

          updated.latestEnhancedStatus mustBe enhancedStatus
          assertStoredStatus(enhancedStatus)

          val notifications = notificationRepository.findAll("details.mrn", mrn).futureValue
          notifications.map(_.details.status) mustBe Seq(submissionStatus)
        }

        "place the Submission in the 'seized' StatusGroup and not in the 'submitted' one" in {
          receive(functionCode)

          submissionRepository.countSubmissionsInGroup(eori, SeizedOrDestroyedStatuses).futureValue mustBe 1
          submissionRepository.countSubmissionsInGroup(eori, SubmittedStatuses).futureValue mustBe 0

          val page = submissionRepository.fetchFirstPage(eori, SeizedOrDestroyedStatuses, pageData).futureValue
          page.map(_.uuid) mustBe Seq(submission.uuid)

          submissionRepository.fetchFirstPage(eori, SubmittedStatuses, pageData).futureValue mustBe empty
        }
      }
  }
}

class SeizedAndDestroyedNotificationDisabledISpec extends SeizedAndDestroyedNotificationISpecBase {

  override val featureEnabled: Boolean = false

  "AppConfig" should {
    "have the seizedAndDestroyed feature disabled" in {
      instanceOf[AppConfig].isSeizedAndDestroyedEnabled mustBe false
    }
  }

  List(("19", "DMSSEZ"), ("20", "DMSDTY")).foreach { case (functionCode, dmsName) =>
    s"receiving a $dmsName notification (function code $functionCode) with the feature disabled" should {

      "parse it as UNKNOWN" in {
        val parsed = notificationFactory.buildNotifications(unparsedNotification(functionCode))
        parsed.map(_.details.status) mustBe Seq(SubmissionStatus.UNKNOWN)
      }

      "not place the Submission in the 'seized' StatusGroup" in {
        val updated = receive(functionCode)

        updated.latestEnhancedStatus mustBe UNKNOWN
        assertStoredStatus(UNKNOWN)

        submissionRepository.countSubmissionsInGroup(eori, SeizedOrDestroyedStatuses).futureValue mustBe 0
        submissionRepository.fetchFirstPage(eori, SeizedOrDestroyedStatuses, pageData).futureValue mustBe empty
      }
    }
  }
}
