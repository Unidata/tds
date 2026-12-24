/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

plugins {
  id("tds-java-base-conventions")
  application
}

dependencies {
  implementation(platform(project(":tds-platform")))

  runtimeOnly(project(":tds-gcdm"))
  runtimeOnly(project(":tds-ugrid"))

  runtimeOnly(tdsLibs.ucar.uicdm)
}

application { mainClass = "ucar.nc2.ui.ToolsUI" }
