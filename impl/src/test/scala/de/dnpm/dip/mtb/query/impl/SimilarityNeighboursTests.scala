package de.dnpm.dip.mtb.query.impl


import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.must.Matchers._


class SimilarityNeighboursTests
extends AnyFlatSpec
with SimilarityTestSupport
{
  "Similarity search" must "find a planted neighbour first among generated patient records" in {
    val query = generated()
    val neighbour = renamed(query,"planted-neighbour")
    val db = database()
    save(db,Vector.fill(20)(generated()) ++ Seq(query,neighbour))
    val similarityService = service(db)
    val result = ready(similarityService.search(request(query.id.value,similarityService.config.metrics.head),"user"))
    result.results.head.patientId mustBe neighbour.id.value
  }

}
