package de.dnpm.dip.mtb.query.impl


import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import scala.concurrent.Future
import scala.jdk.CollectionConverters._
import scala.io.Source
import cats.Monad
import de.dnpm.dip.connector.FakeConnector
import de.dnpm.dip.model.{
  Snapshot
}
import de.dnpm.dip.mtb.query.api._
import de.dnpm.dip.service.auth.{
  Permissions,
  Roles
}
import de.dnpm.dip.service.query.{
  InMemPreparedQueryDB,
  Query,
  QueryService
}
import de.dnpm.dip.similarity.core.{
  ExplanationRequest,
  SearchRequest,
  SimilarityError,
  UseCase
}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.must.Matchers._
import play.api.libs.json._


class SimilarityLifecycleTests
extends AnyFlatSpec
with SimilarityTestSupport
{
  private val verifyNoSimilarityThreadsProp =
    "dnpm.dip.similarity.verifyNoSimilarityThreads"

  "A disabled similarity service" must "avoid creating an engine, index or audit" in {
    def similarityThreads =
      Thread.getAllStackTraces
        .keySet()
        .asScala
        .filter(_.getName.matches("similarity-[0-9]+"))

    val isolated = sys.props.get(verifyNoSimilarityThreadsProp).contains("true")
    if (isolated) similarityThreads mustBe empty
    val calls = new AtomicInteger
    val dir = auditDir()
    val failOnEngineCreation = () => {
      calls.incrementAndGet()
      fail("disabled service called its engine factory")
    }
    val similarityService = new MTBSimilarityServiceImpl(database(),Some(dir),() => false,failOnEngineCreation)
    val searchRequest = SearchRequest("v0.3",UseCase.MTB,"absent",None,None,Map.empty,None,None,None)
    await(similarityService.indexPatient("absent",None,"user")) must matchPattern {
      case Left(_: SimilarityError.NotFound) =>
    }
    await(similarityService.search(searchRequest,"user")) must matchPattern {
      case Left(_: SimilarityError.NotFound) =>
    }
    val explanation = ExplanationRequest.of(searchRequest,Map.empty,"candidate")
    await(similarityService.explain(explanation,"user")) must matchPattern {
      case Left(_: SimilarityError.NotFound) =>
    }
    calls.get mustBe 0
    dir.list() mustBe empty
    if (isolated) similarityThreads mustBe empty
  }

  "Similarity bootstrap" must "report NotReady until the initial database query completes" in {
    val inner = new SimilarityPausedDB
    val db = database(inner)
    val record = generated()
    save(db,Seq(record))
    val dir = auditDir()
    val similarityService = new MTBSimilarityServiceImpl(db,Some(dir),() => true)
    await(inner.entered.future)
    similarityService.config.metrics.foreach { descriptor =>
      await(similarityService.indexPatient(record.id.value,Some(descriptor.id),"user")) mustBe
        Left(SimilarityError.NotReady)
      val searchRequest = request(record.id.value,descriptor)
      await(similarityService.search(searchRequest,"user")) mustBe Left(SimilarityError.NotReady)
      val explanation = ExplanationRequest.of(searchRequest,Map.empty,"candidate")
      await(similarityService.explain(explanation,"user")) mustBe Left(SimilarityError.NotReady)
    }
    lines(dir).size mustBe similarityService.config.metrics.size * 3
    lines(dir).foreach { entry =>
      (entry \ "outcome").as[String] mustBe "NOT_READY"
      (entry \ "metric").as[String] must not be empty
    }
    inner.initial.success(Right(Seq(Query.Match(Snapshot.of(record),None))))
    similarityService.config.metrics.foreach { descriptor =>
      ready(similarityService.indexPatient(record.id.value,Some(descriptor.id),"user")).patientId mustBe record.id.value
      ready(similarityService.search(request(record.id.value,descriptor),"user")).counts.checked mustBe 0
    }
  }

  "Query service commands" must "propagate saves and deletes to the shared similarity index" in {
    val db = database()
    val similarityService = service(db)
    val query = new MTBQueryServiceImpl(
      new InMemPreparedQueryDB[Future,Monad,MTBQueryCriteria],db,FakeConnector[Future],false
    )
    val record = generated()
    eventuallyCheck {
      await(similarityService.indexPatient(record.id.value,None,"user")) must matchPattern {
        case Left(_: SimilarityError.NotFound) =>
      }
    }

    await(query ! QueryService.Save(record)).isRight mustBe true
    eventuallyCheck {
      await(similarityService.indexPatient(record.id.value,None,"user"))
        .toOption
        .map(_.patientId) mustBe Some(record.id.value)
    }
    await(query ! QueryService.Delete(record.id)) mustBe Right(QueryService.Deleted(record.id))
    eventuallyCheck {
      await(similarityService.indexPatient(record.id.value,None,"user")) must matchPattern {
        case Left(_: SimilarityError.NotFound) =>
      }
    }
  }

  "The plain database" must "expose saves and deletes in the next search" in {
    val db = database()
    val record = generated()
    save(db,Seq(record))
    val similarityService = service(db)
    val searchRequest = request(record.id.value,similarityService.config.metrics.head)
    ready(similarityService.search(searchRequest,"user")).counts.checked mustBe 0

    val candidate = renamed(record,"saved-candidate")
    save(db,Seq(candidate))
    val afterSave = await(similarityService.search(searchRequest,"user")).toOption.get
    afterSave.counts.checked mustBe 1
    afterSave.results.map(_.patientId) mustBe Seq(candidate.id.value)
    await(similarityService.search(searchRequest,"user")).toOption.get mustBe afterSave

    await(db.delete(candidate.id)).isRight mustBe true
    val afterDelete = await(similarityService.search(searchRequest,"user")).toOption.get
    afterDelete.counts.checked mustBe 0
    afterDelete.results mustBe empty
  }

  "Similarity providers" must "expose permissions, roles and ordered SPI registrations" in {
    MTBSimilarityService.getInstance.isSuccess mustBe true
    Permissions.getAll.exists(_.name == "mtb_similarity_search") mustBe true
    val role = Roles.getAll.find(_.name == "mtb_similarity_rights").get
    role.permissions.exists(_.name == "mtb_similarity_search") mustBe true
    val registrations = Seq(
      "de.dnpm.dip.service.auth.PermissionsSPI" -> Seq(
        "de.dnpm.dip.mtb.query.api.MTBQueryPermissionsSPI",
        "de.dnpm.dip.mtb.query.api.MTBPatientDirectoryPermissionsSPI",
        "de.dnpm.dip.mtb.query.api.MTBSimilarityPermissionsSPI"
      ),
      "de.dnpm.dip.service.auth.RolesSPI" -> Seq(
        "de.dnpm.dip.mtb.query.api.MTBQueryRolesSPI",
        "de.dnpm.dip.mtb.query.api.MTBPatientDirectoryRolesSPI",
        "de.dnpm.dip.mtb.query.api.MTBSimilarityRolesSPI"
      ),
      "de.dnpm.dip.mtb.query.api.MTBSimilarityServiceProvider" -> Seq(
        "de.dnpm.dip.mtb.query.impl.MTBSimilarityServiceProviderImpl"
      )
    )
    registrations.foreach { case (name,expected) =>
      val source = Source.fromResource(s"META-INF/services/$name")
      val text = try source.mkString finally source.close()
      text must endWith ("\n")
      text.linesIterator.toVector mustBe expected
    }
  }

  "Similarity audit" must "write one chained entry with the selected metric for each outcome" in {
    val db = database()
    val record = generated()
    save(db,Seq(record,renamed(record,"audit-candidate")))
    val dir = auditDir()
    val similarityService = new MTBSimilarityServiceImpl(db,Some(dir),() => true)
    val descriptor = similarityService.config.metrics.head
    lines(dir) mustBe empty
    ready(similarityService.indexPatient(record.id.value,Some(descriptor.id),"audit-user"))
    val initial = lines(dir)
    val named = await(similarityService.indexPatient(record.id.value,Some(descriptor.id),"audit-user")).toOption.get
    val default = await(similarityService.indexPatient(record.id.value,None,"audit-user")).toOption.get
    Json.toJson(named) mustBe Json.toJson(default)
    await(similarityService.indexPatient(record.id.value,Some("unknown"),"audit-user")) must matchPattern {
      case Left(_: SimilarityError.Invalid) =>
    }
    await(similarityService.indexPatient("absent",None,"audit-user")) must matchPattern {
      case Left(_: SimilarityError.NotFound) =>
    }
    val searchRequest = request(record.id.value,descriptor)
    await(similarityService.search(searchRequest,"audit-user")).isRight mustBe true
    await(similarityService.search(searchRequest.copy(contract = "v0.2"),"audit-user")) mustBe
      Left(SimilarityError.Incompatible(List("v0.3")))
    val invalidRequest = searchRequest.copy(parameters = Map("unknown" -> JsString("audit-secret")))
    await(similarityService.search(invalidRequest,"audit-user")).isLeft mustBe true
    val explanation = ExplanationRequest.of(searchRequest,Map.empty,"audit-candidate")
    await(similarityService.explain(explanation,"audit-user")).isRight mustBe true
    val entries = lines(dir).drop(initial.size)
    entries.size mustBe 8
    entries.map(entry => (entry \ "outcome").as[String]) mustBe
      Vector("OK","OK","INVALID","NOT_FOUND","OK","INCOMPATIBLE","INVALID","OK")
    entries.map(entry => (entry \ "metric").get) mustBe Vector(
      JsString(descriptor.id),JsString(descriptor.id),JsString("unknown"),JsNull,
      JsString(descriptor.id),JsString(descriptor.id),JsString(descriptor.id),JsString(descriptor.id)
    )
    entries.zipWithIndex.foreach { case (entry,position) =>
      (entry \ "user").as[String] mustBe "audit-user"
      (entry \ "useCase").as[String] mustBe "MTB"
      val action =
        if (position < 4) "INDEX_PATIENT"
        else if (position < 7) "SEARCH"
        else "EXPLAIN"
      (entry \ "action").as[String] mustBe action
      if (position < 7) (entry \ "candidateHmac").get mustBe JsNull
      val previous = if (position == 0) initial.last else entries(position - 1)
      val hash = MessageDigest.getInstance("SHA-256")
        .digest(Json.stringify(previous).getBytes(UTF_8))
        .map(byte => f"${byte & 0xff}%02x")
        .mkString
      (entry \ "prevHash").as[String] mustBe hash
    }
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(new SecretKeySpec(Files.readAllBytes(dir.toPath.resolve("audit.key")),"HmacSHA256"))
    val candidateHmac = mac.doFinal("audit-candidate".getBytes(UTF_8))
      .map(byte => f"${byte & 0xff}%02x")
      .mkString
    (entries.last \ "candidateHmac").as[String] mustBe candidateHmac
    (entries.last \ "resultCount").as[Int] mustBe 1
    entries.mkString must not include "audit-candidate"
    entries.mkString must not include "audit-secret"
  }
}
