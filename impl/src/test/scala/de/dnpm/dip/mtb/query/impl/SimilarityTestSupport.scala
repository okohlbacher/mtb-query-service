package de.dnpm.dip.mtb.query.impl


import java.io.File
import java.nio.file.{
  Files,
  Paths
}
import scala.annotation.tailrec
import scala.concurrent.{
  Await,
  ExecutionContext,
  Future
}
import scala.concurrent.duration._
import scala.io.Source
import scala.util.Random
import cats.{
  Applicative,
  Id => Identity,
  Monad
}
import cats.instances.future._
import de.dnpm.dip.coding.CodeSystemProvider
import de.dnpm.dip.coding.icd.ICD10GM
import de.dnpm.dip.model.{
  Id,
  Patient,
  Site
}
import de.dnpm.dip.mtb.model.MTBPatientRecord
import de.dnpm.dip.mtb.model.Completers._
import de.dnpm.dip.mtb.gens.Generators._
import de.dnpm.dip.mtb.query.api.MTBQueryCriteria
import de.dnpm.dip.similarity.core.{
  MetricDescriptor,
  SearchRequest,
  SimilarityError,
  UseCase
}
import de.dnpm.dip.service.query.LocalDB
import de.dnpm.dip.util.Completer.syntax._
import de.ekut.tbi.generators.Gen
import org.scalatest.concurrent.Eventually._
import org.scalatest.matchers.must.Matchers._
import org.scalatest.time.{
  Millis,
  Seconds,
  Span
}
import play.api.libs.json._


private[impl] trait SimilarityTestSupport
{
  type DB = LocalDB[Future,Monad[Future],MTBQueryCriteria,MTBPatientRecord]

  implicit protected val ec: ExecutionContext = ExecutionContext.global
  implicit protected val env: Monad[Future] = catsStdInstancesForFuture(ec)
  implicit private val rnd: Random = new Random(20261204L)
  @annotation.unused implicit private lazy val icd10gm: CodeSystemProvider[ICD10GM,Identity,Applicative[Identity]] =
    ICD10GM.Catalogs
      .getInstance[Identity]
      .get

  private val site = sys.props.getOrElseUpdate(Site.PROP,"UKx:Musterlingen")

  protected def generated(): MTBPatientRecord = {
    require(site.nonEmpty)
    Gen.of[MTBPatientRecord]
      .next
      .complete
  }

  protected def await[A](
    future: Future[A]
  ): A =
    Await.result(future,10.seconds)

  protected def eventuallyCheck[A](
    check: => A
  ): Unit =
    eventually(timeout(Span(10,Seconds)),interval(Span(10,Millis))) {
      check
      ()
    }

  protected def ready[A](
    call: => Future[Either[SimilarityError,A]]
  ): A = {
    val deadline = 10.seconds.fromNow

    @tailrec
    def poll(): A = {
      val result = await(call)
      if (result == Left(SimilarityError.NotReady) && deadline.hasTimeLeft()) {
        Thread.sleep(10L)
        poll()
      }
      else {
        result.isRight mustBe true
        result.toOption.get
      }
    }

    poll()
  }

  protected def database(
    inner: InMemMTBLocalDB = new InMemMTBLocalDB(true)
  ): DB =
    inner

  protected def auditDir(): File = {
    val parent = Files.createDirectories(Paths.get("target","similarity-tests"))
    Files.createTempDirectory(parent,"audit-")
      .toFile
  }

  protected def service(
    db: DB
  ): MTBSimilarityServiceImpl =
    new MTBSimilarityServiceImpl(db,Some(auditDir()),() => true)

  protected def save(
    db: DB,
    records: Seq[MTBPatientRecord]
  ): Unit =
    records.foreach(record => await(db.save(record)).isRight mustBe true)

  protected def renamed(
    record: MTBPatientRecord,
    id: String
  ): MTBPatientRecord =
    record.copy(patient = record.patient.copy(id = Id[Patient](id)))

  protected def request(
    id: String,
    descriptor: MetricDescriptor
  ): SearchRequest =
    SearchRequest(
      "v0.3",UseCase.MTB,id,Some(descriptor.id),None,Map.empty,Some(Map.empty),
      Some(descriptor.labels.minBy(_.rank).id),Some(200)
    )

  protected def lines(
    dir: File
  ): Vector[JsValue] =
    Option(dir.listFiles())
      .toVector
      .flatten
      .filter(_.getName.endsWith(".jsonl"))
      .sortBy(_.getName)
      .toVector
      .flatMap { file =>
        val source = Source.fromFile(file,"UTF-8")
        try {
          source.getLines()
            .map(Json.parse)
            .toVector
        }
        finally source.close()
      }
}
