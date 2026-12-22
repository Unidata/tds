/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

plugins { id("tds-platform-conventions") }

description =
  "Platform containing the test-only dependencies of the public artifacts that comprise the THREDDS Data Server."

extra["project.title"] = "TDS test-only 3rd party libraries"

// allow references to other BOMs
javaPlatform.allowDependencies()

dependencies {
  api(platform(tdsLibs.junit.bom))

  constraints {
    api(tdsLibs.beust.jcommander)
    api(tdsLibs.commons.io)
    api(tdsLibs.google.truth)
    api(tdsLibs.hamcrest.core)
    api(tdsLibs.jaxen)
    api(tdsLibs.junit.jupiterApi)
    api(tdsLibs.junit.jupiterParams)
    api(tdsLibs.logback.classic)
    api(tdsLibs.mockito.core)
    api(tdsLibs.springframework.beans)
    api(tdsLibs.springframework.context)
    api(tdsLibs.springframework.core)
    api(tdsLibs.springframework.springTest)
    api(tdsLibs.ucar.cdmTestUtils)
    api(tdsLibs.xmlunit.core)

    runtime(tdsLibs.junit.platformLauncher)
    runtime(tdsLibs.junit.jupiterEngine)
    runtime(tdsLibs.logback.classic)
  }
}
