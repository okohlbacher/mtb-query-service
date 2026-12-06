package de.dnpm.dip.mtb.query.impl


import java.io.File
import scala.concurrent.Future
import cats.Monad
import cats.instances.future._
import de.dnpm.dip.service.query.LocalDB
import de.dnpm.dip.mtb.model.MTBPatientRecord
import de.dnpm.dip.mtb.query.api.{
  MTBQueryCriteria,
  MTBSimilarityService,
  MTBSimilarityServiceProvider
}
import de.dnpm.dip.similarity.core.{
  SimilarityEngine,
  SimilarityFeature
}
import de.dnpm.dip.similarity.dip.IndexedSimilarityService
import de.dnpm.dip.similarity.mtb.{
  MTBAdapter,
  MTBEntry
}


class MTBSimilarityServiceImpl
(
  db: LocalDB[Future,Monad[Future],MTBQueryCriteria,MTBPatientRecord],
  auditDir: Option[File],
  enabled: () => Boolean = () => SimilarityFeature.enabled,
  newEngine: () => SimilarityEngine[MTBPatientRecord,MTBEntry] = () => SimilarityEngine.load(new MTBAdapter)
)
extends IndexedSimilarityService[Monad,MTBQueryCriteria,MTBPatientRecord,MTBEntry](
  "MTB",db,newEngine,ec => catsStdInstancesForFuture(ec),auditDir,enabled
)
with MTBSimilarityService


object MTBSimilarityServiceImpl
{
  private[impl] lazy val instance =
    new MTBSimilarityServiceImpl(
      MTBLocalDB.instance,
      Option(System.getProperty(MTBLocalDB.dataDirProp))
        .map(dir => new File(s"$dir/similarity/audit/mtb"))
    )
}


class MTBSimilarityServiceProviderImpl extends MTBSimilarityServiceProvider
{
  override def getInstance: MTBSimilarityService =
    MTBSimilarityServiceImpl.instance
}
