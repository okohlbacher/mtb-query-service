package de.dnpm.dip.mtb.query.api


import scala.concurrent.Future
import de.dnpm.dip.similarity.core.SimilarityService
import de.dnpm.dip.util.{
  SPI,
  SPILoader
}


/** Own-site similar-patients search; obtained through MTBSimilarityService.getInstance, active only when dnpm.dip.similarity.enabled=true. */
trait MTBSimilarityService extends SimilarityService[Future]

trait MTBSimilarityServiceProvider extends SPI[MTBSimilarityService]

object MTBSimilarityService extends SPILoader[MTBSimilarityServiceProvider]
