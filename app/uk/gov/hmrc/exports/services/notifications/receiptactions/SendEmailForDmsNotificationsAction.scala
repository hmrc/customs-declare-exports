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

import uk.gov.hmrc.exports.config.AppConfig
import uk.gov.hmrc.exports.models.declaration.submissions.SubmissionStatus.{ADDITIONAL_DOCUMENTS_REQUIRED, DETAINED, GOODS_DESTROYED, GOODS_SEIZED}
import uk.gov.hmrc.exports.models.emails.SendEmailDetails
import uk.gov.hmrc.exports.repositories.{ParsedNotificationRepository, SendEmailWorkItemRepository}

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class SendEmailForDmsNotificationsAction @Inject() (
  notificationRepository: ParsedNotificationRepository,
  sendEmailWorkItemRepository: SendEmailWorkItemRepository,
  appConfig: AppConfig
)(implicit ec: ExecutionContext) {

  private val dmsNotificationStates = Set(ADDITIONAL_DOCUMENTS_REQUIRED, DETAINED)

  private val seizedAndDestroyedStates = Set(GOODS_SEIZED, GOODS_DESTROYED)

  private def validDmsNotificationStates =
    if (appConfig.isSeizedAndDestroyedEnabled) dmsNotificationStates ++ seizedAndDestroyedStates else dmsNotificationStates

  def execute(actionId: String): Future[Unit] =
    notificationRepository.findAll("actionId", actionId).map { notifications =>
      notifications.map { notification =>
        if (validDmsNotificationStates.contains(notification.details.status)) {
          val sendEmailDetails =
            SendEmailDetails(notificationId = notification._id, actionId = notification.actionId, mrn = notification.details.mrn)
          sendEmailWorkItemRepository.pushNew(sendEmailDetails)
        } else {
          Future.successful((): Unit)
        }
      }
    }

}
