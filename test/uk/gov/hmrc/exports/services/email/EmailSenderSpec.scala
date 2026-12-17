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

package uk.gov.hmrc.exports.services.email

import org.bson.types.ObjectId
import org.mockito.ArgumentMatchers.{any, anyString, eq as eqTo}
import testdata.{ExportsTestData, SubmissionTestData}
import testdata.notifications.NotificationTestData
import testdata.ExportsTestData.mrn
import uk.gov.hmrc.exports.base.UnitSpec
import uk.gov.hmrc.exports.connectors.{CustomsDataStoreConnector, EmailConnector}
import uk.gov.hmrc.exports.models.emails.SendEmailResult.{BadEmailRequest, EmailAccepted, InternalEmailServiceError, MissingData}
import uk.gov.hmrc.exports.models.emails.*
import uk.gov.hmrc.exports.repositories.SubmissionRepository

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import org.mockito.Mockito.*
import uk.gov.hmrc.exports.models.declaration.submissions.SubmissionStatus.{ADDITIONAL_DOCUMENTS_REQUIRED, DETAINED, GOODS_DESTROYED, GOODS_SEIZED}

class EmailSenderSpec extends UnitSpec {

  private val submissionRepository = mock[SubmissionRepository]
  private val customsDataStoreConnector = mock[CustomsDataStoreConnector]
  private val emailConnector = mock[EmailConnector]

  private val emailSender = new EmailSender(submissionRepository, customsDataStoreConnector, emailConnector)

  override def beforeEach(): Unit = {
    super.beforeEach()

    reset(submissionRepository, customsDataStoreConnector, emailConnector)
  }

  override def afterEach(): Unit = {
    reset(submissionRepository, customsDataStoreConnector, emailConnector)
    super.afterEach()
  }

  private val sendEmailDetails = SendEmailDetails(ObjectId.get, mrn, actionId = "actionId")

  "EmailSender on sendEmailForDmsDocNotification" when {

    val testSubmission = SubmissionTestData.submission
    val testVerifiedEmailAddress: Email = ExportsTestData.verifiedEmailAddress
    val testNotification = NotificationTestData.notification

    "everything works correctly" should {

      "return successful Future" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(EmailAccepted))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue mustBe EmailAccepted
      }

      "call SubmissionRepository with correct parameters" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(EmailAccepted))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue

        verify(submissionRepository).findOne(any[String], eqTo(sendEmailDetails.actionId))
      }

      "call CustomsDataStoreConnector with correct parameters" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(EmailAccepted))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue

        val expectedEori = testSubmission.eori
        verify(customsDataStoreConnector).getEmailAddress(eqTo(expectedEori))(any())
      }

      "call EmailConnector with correct parameters" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(EmailAccepted))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue

        val expectedSendEmailRequest = SendEmailRequest(
          List(testVerifiedEmailAddress.address),
          TemplateId.DMSDOC_NOTIFICATION,
          EmailParameters(Map(EmailParameter.MRN -> testNotification.details.mrn))
        )
        verify(emailConnector).sendEmail(eqTo(expectedSendEmailRequest))(any())
      }
    }

    "the notification is a DMSDET" should {
      "call EmailConnector with the 'dmsdet_notification' template and the MRN only" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(EmailAccepted))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, DETAINED).futureValue mustBe EmailAccepted

        val expectedSendEmailRequest = SendEmailRequest(
          List(testVerifiedEmailAddress.address),
          TemplateId.DMSDET_NOTIFICATION,
          EmailParameters(Map(EmailParameter.MRN -> sendEmailDetails.mrn))
        )
        verify(emailConnector).sendEmail(eqTo(expectedSendEmailRequest))(any())
      }
    }

    List(GOODS_SEIZED -> "seized", GOODS_DESTROYED -> "destroyed").foreach { case (status, notificationStatus) =>
      s"the notification status is $status" should {
        s"call EmailConnector with the 'sezdty_notification' template and notificationStatus '$notificationStatus'" in {
          when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
          when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
          when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(EmailAccepted))

          emailSender.sendEmailForDmsNotification(sendEmailDetails, status).futureValue mustBe EmailAccepted

          val expectedSendEmailRequest = SendEmailRequest(
            List(testVerifiedEmailAddress.address),
            TemplateId.SEZDTY_NOTIFICATION,
            EmailParameters(Map(EmailParameter.MRN -> sendEmailDetails.mrn, EmailParameter.NOTIFICATION_STATUS -> notificationStatus))
          )
          verify(emailConnector).sendEmail(eqTo(expectedSendEmailRequest))(any())
        }
      }
    }

    "SubmissionRepository returns empty Option" should {

      "return successful Future with MissingData" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(None))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue mustBe MissingData
      }

      "not call CustomsDataStoreConnector" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(None))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue

        verifyNoInteractions(customsDataStoreConnector)
      }

      "not call EmailConnector" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(None))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue

        verifyNoInteractions(emailConnector)
      }
    }

    "CustomsDataStoreConnector returns empty Option" should {

      "return successful Future with MissingData" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(None))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue mustBe MissingData
      }

      "not call EmailConnector" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(None))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue

        verifyNoInteractions(emailConnector)
      }
    }

    "EmailConnector returns BadEmailRequest" should {

      "return successful Future with ServerResponse" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any())).thenReturn(Future.successful(BadEmailRequest("Test BadEmailRequest message")))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue mustBe BadEmailRequest(
          "Test BadEmailRequest message"
        )
      }
    }

    "EmailConnector returns InternalEmailServiceError" should {

      "return successful Future with ServerResponse" in {
        when(submissionRepository.findOne(any[String], any[String])).thenReturn(Future.successful(Some(testSubmission)))
        when(customsDataStoreConnector.getEmailAddress(anyString())(any())).thenReturn(Future.successful(Some(testVerifiedEmailAddress)))
        when(emailConnector.sendEmail(any[SendEmailRequest])(any()))
          .thenReturn(Future.successful(InternalEmailServiceError("Test InternalEmailServiceError message")))

        emailSender.sendEmailForDmsNotification(sendEmailDetails, ADDITIONAL_DOCUMENTS_REQUIRED).futureValue mustBe InternalEmailServiceError(
          "Test InternalEmailServiceError message"
        )
      }
    }
  }
}
