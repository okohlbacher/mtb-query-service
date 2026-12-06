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


  "Patient directory permissions" must "expose only the read permission with its German texts" in {

    MTBPatientDirectoryPermissions.Read.toString mustBe "mtb_patient_directory_read"
    MTBPatientDirectoryPermissions.values.toSet mustBe Set(MTBPatientDirectoryPermissions.Read)
    MTBPatientDirectoryPermissions.permissions mustBe Set(
      Permission(
        "mtb_patient_directory_read",
        "MTB: Eigene Fälle einsehen",
        Some("MTB-Such-Modul: Patienten des eigenen Standorts auflisten und per Pseudonym suchen")
      )
    )

  }


  "Patient directory roles" must "expose only the directory role with its German texts" in {

    MTBPatientDirectoryRoles.roles mustBe Set(
      Role(
        "mtb_patient_directory_rights",
        "MTB: Eigene Fälle",
        MTBPatientDirectoryPermissions.permissions,
        Some("MTB: Liste der Patienten des eigenen Standorts mit Suche nach Pseudonym; wirksam nur zusammen mit „MTB: Privilegierte Rechte Such-Modul“")
      )
    )

  }


  "Patient directory permission and role providers" must "be discoverable through the loaders" in {

    Permissions.getAll.filter(_.name == "mtb_patient_directory_read") mustBe
      MTBPatientDirectoryPermissions.permissions
    Roles.getAll.filter(_.name == "mtb_patient_directory_rights") mustBe
      MTBPatientDirectoryRoles.roles

  }


  "The loaded patient directory role" must "be the only role holding exactly the directory permission" in {

    val roles = Roles.getAll
    roles.find(_.name == "mtb_patient_directory_rights").get.permissions.map(_.name) mustBe
      Set("mtb_patient_directory_read")
    roles.filter(_.permissions.exists(_.name == "mtb_patient_directory_read")).map(_.name) mustBe
      Set("mtb_patient_directory_rights")

  }


  "The loaded query roles" must "retain their original permission sets" in {

    val roles = Roles.getAll
    val basicPermissions = Set(
      "mtb_query_submit",
      "mtb_result_summary_read",
      "mtb_patient_matches_read"
    )

    roles.filter(_.name == "mtb_basic_query_rights").map(_.permissions.map(_.name)) mustBe
      Set(basicPermissions)
    roles.filter(_.name == "mtb_privileged_query_rights").map(_.permissions.map(_.name)) mustBe
      Set(basicPermissions + "mtb_patient_record_read")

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
