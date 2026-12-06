package de.dnpm.dip.mtb.query.impl


import scala.concurrent.{
  Future,
  Promise
}
import cats.Monad
import de.dnpm.dip.mtb.model.MTBPatientRecord
import de.dnpm.dip.mtb.query.api.MTBQueryCriteria
import de.dnpm.dip.service.query.Query


private[impl] class SimilarityPausedDB extends InMemMTBLocalDB(false)
{
  val entered = Promise[Unit]()
  val initial = Promise[Either[String,Seq[Query.Match[MTBPatientRecord,MTBQueryCriteria]]]]()

  override def ?(
    @annotation.unused criteria: Option[MTBQueryCriteria]
  )(
    implicit
    @annotation.unused env: Monad[Future]
  ) = {
    entered.trySuccess(())
    initial.future
  }
}
