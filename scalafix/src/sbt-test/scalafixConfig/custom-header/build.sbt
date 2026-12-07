// A custom header: set once at ThisBuild (both configurations inherit it), then overridden to
// "" (no header) for Test only.
ThisBuild / scalaVersion := "2.13.18"
ThisBuild / Compile / scalafixConfiguredRules := Seq("DisableSyntax")
ThisBuild / Test / scalafixConfiguredRules := Seq("DisableSyntax")
ThisBuild / scalafixConfiguredHeader := "# Managed by the platform team."
ThisBuild / Test / scalafixConfiguredHeader := ""

lazy val root = project.in(file("."))

val checkCustomHeader =
  taskKey[Unit]("A build-level header applies to Compile; a Test override of \"\" omits it")
checkCustomHeader := {
  val mainTxt = IO.read((Compile / scalafixConfiguredFile).value)
  val testTxt = IO.read((Test / scalafixConfiguredFile).value)
  assert(
    mainTxt.startsWith("# Managed by the platform team.\n\nrules"),
    s"Compile config missing custom header:\n$mainTxt",
  )
  assert(testTxt.startsWith("rules"), s"Test config should have no header:\n$testTxt")
}
