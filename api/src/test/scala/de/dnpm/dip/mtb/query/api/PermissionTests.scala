package de.dnpm.dip.mtb.query.api


import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.must.Matchers._
import de.dnpm.dip.service.auth.{
  Permission,
  Permissions,
  Role,
  Roles
}


class PermissionTests extends AnyFlatSpec
{

  val spiTry = 
    Permissions.getInstance


  "PermissionSPI" must "have worked" in {

    spiTry.isSuccess mustBe true
   
  }


  "Permission set" must "be non-empty" in {

    Permissions.getAll must not be (empty)

  }


  "Pattern matching of permission names" must "have been successful" in {

    MTBQueryPermissions
      .permissions
      .map(_.name)
      .collect { case MTBQueryPermissions(p) => p }
      .toSet must equal (MTBQueryPermissions.values.toSet)

  }


  "Similarity permissions" must "retain their code and texts" in {

    MTBSimilarityPermissions.Search.toString mustBe "mtb_similarity_search"
    MTBSimilarityPermissions.values.toSet mustBe Set(MTBSimilarityPermissions.Search)
    MTBSimilarityPermissions.permissions mustBe Set(
      Permission(
        "mtb_similarity_search",
        "MTB: Ähnliche Patienten suchen",
        Some("MTB-Such-Modul: Suche nach ähnlichen Patienten am eigenen Standort")
      )
    )

  }


  "Similarity roles" must "retain their code, texts and permissions" in {

    MTBSimilarityRoles.SimilarityRights mustBe Role(
      "mtb_similarity_rights",
      "MTB: Rechte Ähnliche-Patienten-Suche",
      MTBSimilarityPermissions.permissions,
      Some("MTB: Suche nach ähnlichen Patienten am eigenen Standort")
    )
    MTBSimilarityRoles.roles mustBe Set(MTBSimilarityRoles.SimilarityRights)

  }


  "Similarity permission and role providers" must "remain discoverable" in {

    new MTBSimilarityPermissionsSPI().getInstance mustBe MTBSimilarityPermissions
    new MTBSimilarityRolesSPI().getInstance mustBe MTBSimilarityRoles
    Permissions.getAll must contain allElementsOf MTBSimilarityPermissions.permissions
    Roles.getAll must contain allElementsOf MTBSimilarityRoles.roles

  }

}
