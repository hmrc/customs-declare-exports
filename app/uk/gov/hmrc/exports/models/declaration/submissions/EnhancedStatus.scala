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

package uk.gov.hmrc.exports.models.declaration.submissions

import play.api.libs.json.Format
import uk.gov.hmrc.exports.models.declaration.notifications.ParsedNotification
import uk.gov.hmrc.exports.util.EnumJson

object EnhancedStatus extends Enumeration {

  type EnhancedStatus = Value

  implicit val format: Format[EnhancedStatus.Value] = EnumJson.format(EnhancedStatus)

  val ADDITIONAL_DOCUMENTS_REQUIRED, AMENDED, AWAITING_EXIT_RESULTS, CANCELLED, CLEARED, CUSTOMS_POSITION_DENIED, CUSTOMS_POSITION_GRANTED,
    DECLARATION_HANDLED_EXTERNALLY, ERRORS, EXPIRED_NO_ARRIVAL, EXPIRED_NO_DEPARTURE, GOODS_ARRIVED, GOODS_ARRIVED_MESSAGE, GOODS_HAVE_EXITED,
    QUERY_NOTIFICATION_MESSAGE, RECEIVED, RELEASED, UNDERGOING_PHYSICAL_CHECK, WITHDRAWN, PENDING, REQUESTED_CANCELLATION, ON_HOLD, DETAINED,
    GOODS_SEIZED, GOODS_DESTROYED, UNKNOWN = Value

  lazy val actionRequiredStatuses = Set(ADDITIONAL_DOCUMENTS_REQUIRED, QUERY_NOTIFICATION_MESSAGE, ON_HOLD)

  lazy val cancelledStatuses = Set(CANCELLED, EXPIRED_NO_ARRIVAL, WITHDRAWN, EXPIRED_NO_DEPARTURE)

  lazy val rejectedStatuses = Set(ERRORS)

  lazy val seizedOrDestroyedStatuses = Set(GOODS_SEIZED, GOODS_DESTROYED)

  lazy val submittedStatuses = values &~ rejectedStatuses &~ cancelledStatuses &~ actionRequiredStatuses &~ seizedOrDestroyedStatuses

  private val mappingForACCEPTED = (notificationSummaries: Seq[NotificationSummary]) =>
    if (notificationSummaries.exists(_.enhancedStatus == RECEIVED)) GOODS_ARRIVED_MESSAGE else GOODS_ARRIVED

  private val mappingForCANCELLED = (actions: Seq[Action]) => {
    def isCancellationWithCustomsPositionGranted(action: Action): Boolean =
      action.requestType == CancellationRequest &&
        action.notifications.exists(_.exists(_.enhancedStatus == CUSTOMS_POSITION_GRANTED))

    if (actions.exists(isCancellationWithCustomsPositionGranted)) WITHDRAWN else EXPIRED_NO_DEPARTURE
  }

  val CDS12046 = "CDS12046"

  private val mappingForREJECTED = (notification: ParsedNotification) => {
    val errors = notification.details.errors
    if (errors.isEmpty) CANCELLED
    else if (errors.length > 1 || errors.head.validationCode != CDS12046) ERRORS
    else EXPIRED_NO_ARRIVAL
  }

  // scalastyle:off
  def apply(notification: ParsedNotification, actions: Seq[Action], notificationSummaries: Seq[NotificationSummary]): EnhancedStatus =
    notification.details.status match {
      case SubmissionStatus.ACCEPTED                        => mappingForACCEPTED(notificationSummaries)
      case SubmissionStatus.ADDITIONAL_DOCUMENTS_REQUIRED   => ADDITIONAL_DOCUMENTS_REQUIRED
      case SubmissionStatus.AMENDED                         => AMENDED
      case SubmissionStatus.AWAITING_EXIT_RESULTS           => AWAITING_EXIT_RESULTS
      case SubmissionStatus.CANCELLED                       => mappingForCANCELLED(actions)
      case SubmissionStatus.CLEARED                         => CLEARED
      case SubmissionStatus.CUSTOMS_POSITION_DENIED         => CUSTOMS_POSITION_DENIED
      case SubmissionStatus.CUSTOMS_POSITION_GRANTED        => CUSTOMS_POSITION_GRANTED
      case SubmissionStatus.DECLARATION_HANDLED_EXTERNALLY  => DECLARATION_HANDLED_EXTERNALLY
      case SubmissionStatus.GOODS_HAVE_EXITED_THE_COMMUNITY => GOODS_HAVE_EXITED
      case SubmissionStatus.PENDING                         => PENDING
      case SubmissionStatus.QUERY_NOTIFICATION_MESSAGE      => QUERY_NOTIFICATION_MESSAGE
      case SubmissionStatus.RECEIVED                        => RECEIVED
      case SubmissionStatus.REJECTED                        => mappingForREJECTED(notification)
      case SubmissionStatus.RELEASED                        => RELEASED
      case SubmissionStatus.REQUESTED_CANCELLATION          => REQUESTED_CANCELLATION
      case SubmissionStatus.UNDERGOING_PHYSICAL_CHECK       => UNDERGOING_PHYSICAL_CHECK
      case SubmissionStatus.DETAINED                        => DETAINED
      case SubmissionStatus.GOODS_SEIZED                    => GOODS_SEIZED
      case SubmissionStatus.GOODS_DESTROYED                 => GOODS_DESTROYED
      case _                                                => UNKNOWN
    }
  // scalastyle:on

  import uk.gov.hmrc.exports.models.declaration.submissions.StatusGroup._

  lazy val actionRequiredStatuses_text = actionRequiredStatuses.map(_.toString)
  lazy val cancelledStatuses_text = cancelledStatuses.map(_.toString)
  lazy val rejectedStatuses_text = rejectedStatuses.map(_.toString)
  lazy val seizedOrDestroyedStatuses_text = seizedOrDestroyedStatuses.map(_.toString)
  lazy val submittedStatuses_text = submittedStatuses.map(_.toString)

  def fromStatusGroup(group: StatusGroup): Set[String] =
    group match {
      case ActionRequiredStatuses    => actionRequiredStatuses_text
      case CancelledStatuses         => cancelledStatuses_text
      case RejectedStatuses          => rejectedStatuses_text
      case SeizedOrDestroyedStatuses => seizedOrDestroyedStatuses_text
      case _                         => submittedStatuses_text
    }

  def toStatusGroup(status: EnhancedStatus): StatusGroup =
    if (actionRequiredStatuses.contains(status)) ActionRequiredStatuses
    else if (cancelledStatuses.contains(status)) CancelledStatuses
    else if (rejectedStatuses.contains(status)) RejectedStatuses
    else if (seizedOrDestroyedStatuses.contains(status)) SeizedOrDestroyedStatuses
    else SubmittedStatuses
}

object StatusGroup extends Enumeration {
  type StatusGroup = Value
  implicit val format: Format[StatusGroup.Value] = EnumJson.format(StatusGroup)

  val ActionRequiredStatuses = Value("action")
  val CancelledStatuses = Value("cancelled")
  val RejectedStatuses = Value("rejected")
  val SubmittedStatuses = Value("submitted")
  val SeizedOrDestroyedStatuses = Value("seized")

  import uk.gov.hmrc.exports.models.declaration.submissions.EnhancedStatus._

  def toEnhancedStatus(group: StatusGroup): Set[EnhancedStatus] =
    group match {
      case ActionRequiredStatuses    => actionRequiredStatuses
      case CancelledStatuses         => cancelledStatuses
      case RejectedStatuses          => rejectedStatuses
      case SeizedOrDestroyedStatuses => seizedOrDestroyedStatuses
      case _                         => submittedStatuses
    }
}
