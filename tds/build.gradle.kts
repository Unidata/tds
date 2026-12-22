/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import org.akhikhl.gretty.FarmExtension
import org.akhikhl.gretty.StartBaseTask
import org.cyclonedx.gradle.CyclonedxDirectTask

plugins {
  id("tds-java-library-conventions")
  alias(tdsLibs.plugins.cyclonedx.bom)
  war
  alias(tdsLibs.plugins.gretty)
}

description =
  "The THREDDS Data Server (TDS) is a web server that provides catalog and data access services for " +
    "scientific data using OPeNDAP, OGC WCS and WMS, HTTP, and other remote-data-access protocols."

extra["project.title"] = "THREDDS Data Server (TDS)"

val downloadsDir = rootProject.layout.buildDirectory.dir("downloads").get()

//////////////////////////////////////
// integration testing source setup //
//////////////////////////////////////

sourceSets {
  create("integrationTests") {
    compileClasspath += sourceSets.main.get().output
    compileClasspath += sourceSets.test.get().output
    runtimeClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.test.get().output
  }
  create("freshInstallTests") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
  }
}

val integrationTestsImplementation =
  configurations.named("integrationTestsImplementation") {
    extendsFrom(configurations.implementation.get())
  }
val integrationTestsRuntimeOnly = configurations.named("integrationTestsRuntimeOnly")

configurations.named("integrationTestsRuntimeOnly").configure {
  extendsFrom(configurations.runtimeOnly.get())
}

val freshInstallTestsImplementation =
  configurations.named("freshInstallTestsImplementation") {
    extendsFrom(configurations.implementation.get())
  }
val freshInstallTestsRuntimeOnly = configurations.named("freshInstallTestsRuntimeOnly")

configurations.named("freshInstallTestsRuntimeOnly").configure {
  extendsFrom(configurations.runtimeOnly.get())
}

val gwt = configurations.create("gwt") { extendsFrom(configurations.implementation.get()) }

val gcdm = configurations.create("gcdm")

///////////////////////////
// dependency management //
///////////////////////////

dependencies {
  implementation(platform(project(":tds-platform")))

  // general dependencies
  implementation(project(":tdcommon"))

  implementation(tdsLibs.commons.lang3)
  implementation(tdsLibs.coverity.escapers) // todo: replace with google escapers?
  implementation(tdsLibs.findbugs.jsr305)
  implementation(tdsLibs.guava)
  implementation(tdsLibs.jdom2)
  implementation(tdsLibs.jodaTime)
  implementation(tdsLibs.json)
  implementation(tdsLibs.quartz)
  implementation(tdsLibs.ucar.cdmCore)
  implementation(tdsLibs.ucar.cdmMisc)
  implementation(tdsLibs.ucar.grib)
  implementation(tdsLibs.ucar.httpservices)

  runtimeOnly(project(":tds-ugrid"))

  runtimeOnly(tdsLibs.ucar.bufr)
  runtimeOnly(tdsLibs.ucar.cdmImage)
  runtimeOnly(tdsLibs.ucar.cdmMcidas)
  runtimeOnly(tdsLibs.ucar.cdmRadial)
  runtimeOnly(tdsLibs.ucar.cdmS3)
  runtimeOnly(tdsLibs.ucar.cdmZarr)
  runtimeOnly(tdsLibs.ucar.netcdf4)
  // native jar for libblosc2
  runtimeOnly(tdsLibs.unidata.libblosc2Native)

  // logging
  implementation(tdsLibs.slf4j.api)
  runtimeOnly(tdsLibs.log4j.slf4j2Impl)
  runtimeOnly(tdsLibs.log4j.jakartaWeb)

  /////////////////////////////////////
  // General Web Server Dependencies //
  /////////////////////////////////////

  // Spring
  implementation(tdsLibs.springframework.beans)
  implementation(tdsLibs.springframework.context)
  implementation(tdsLibs.springframework.core)
  implementation(tdsLibs.springframework.web)
  implementation(tdsLibs.springframework.webmvc)

  // Needed for "xmlns:security" schema in applicationContext.xml.
  runtimeOnly(tdsLibs.springsecurity.config)

  // Needed for FilterChainProxy in applicationContext.xml.
  runtimeOnly(tdsLibs.springsecurity.web)

  // servlet
  providedCompile(tdsLibs.jakarta.servletApi)

  // @Resource annotation
  implementation(tdsLibs.jakarta.annotationApi)

  // jstl / jsp
  runtimeOnly(tdsLibs.glassfish.jstl)
  runtimeOnly(tdsLibs.jakarta.jstlApi)

  // JSR 303 (bean validation) with Hibernate Validator
  implementation(tdsLibs.jakarta.validationApi)
  runtimeOnly(tdsLibs.glassfish.expressly)
  runtimeOnly(tdsLibs.hibernate.validator)

  implementation(tdsLibs.thymeleaf.spring6)

  ///////////////////////////////////
  // Service specific dependencies //
  ///////////////////////////////////

  // DAP2
  implementation(project(":opendap-servlet"))
  implementation(tdsLibs.ucar.opendap)

  // DAP4
  implementation(project(":d4servlet"))
  implementation(tdsLibs.ucar.dap4)

  // NCSS
  implementation(tdsLibs.sensorweb.xmlOmV20)
  implementation(tdsLibs.sensorweb.xmlWaterMLV20)
  implementation(tdsLibs.ucar.waterml)

  // threddsIso
  implementation(tdsLibs.nciso.common)

  // edal-java / ncwms related libs
  implementation(tdsLibs.edal.cdm)
  implementation(tdsLibs.edal.common)
  implementation(tdsLibs.edal.godiva)
  implementation(tdsLibs.edal.graphics)
  implementation(tdsLibs.edal.wms)
  implementation(tdsLibs.oro)
  runtimeOnly(tdsLibs.jaxen)

  // GWT for Godiva3
  gwt(tdsLibs.gwt.dev)
  gwt(tdsLibs.gwt.user)

  // add gcdm capabilities to TDS
  gcdm(project(":tds-gcdm"))

  /////////////
  // Testing //
  /////////////

  testImplementation(platform(project(":tds-testing-platform")))

  testImplementation(project(":tds-test-utils"))

  testImplementation(tdsLibs.beust.jcommander) // todo: replace usage with core java
  testImplementation(tdsLibs.commons.io)
  testImplementation(tdsLibs.google.truth)
  testImplementation(tdsLibs.hamcrest.core)
  testImplementation(tdsLibs.jaxen) // Needed for XPath operations in mock tests
  testImplementation(tdsLibs.logback.classic)
  testImplementation(tdsLibs.springframework.springTest)
  testImplementation(tdsLibs.ucar.cdmTestUtils)
  testImplementation(tdsLibs.xmlunit.core)

  testImplementation(tdsLibs.junit.jupiterApi)
  testImplementation(tdsLibs.junit.jupiterParams)

  testRuntimeOnly(tdsLibs.junit.platformLauncher)
  testRuntimeOnly(tdsLibs.junit.jupiterEngine)

  // integration test
  integrationTestsImplementation(platform(project(":tds-testing-platform")))

  integrationTestsImplementation(project(":tds-test-utils"))

  integrationTestsImplementation(tdsLibs.google.truth)
  integrationTestsImplementation(tdsLibs.junit.jupiterApi)
  integrationTestsImplementation(tdsLibs.junit.jupiterParams)
  integrationTestsImplementation(tdsLibs.springframework.springTest)
  integrationTestsImplementation(tdsLibs.ucar.cdmTestUtils)

  integrationTestsRuntimeOnly(tdsLibs.junit.platformLauncher)
  integrationTestsRuntimeOnly(tdsLibs.junit.jupiterEngine)

  // fresh installation tests
  freshInstallTestsImplementation(platform(project(":tds-testing-platform")))

  freshInstallTestsImplementation(project(":tdcommon"))
  freshInstallTestsImplementation(project(":tds-test-utils"))

  freshInstallTestsImplementation(tdsLibs.google.truth)
  freshInstallTestsImplementation(tdsLibs.junit.jupiterApi)
  freshInstallTestsImplementation(tdsLibs.junit.jupiterParams)
  freshInstallTestsImplementation(tdsLibs.slf4j.api)
  freshInstallTestsImplementation(tdsLibs.springframework.beans)
  freshInstallTestsImplementation(tdsLibs.springframework.context)
  freshInstallTestsImplementation(tdsLibs.springframework.core)
  freshInstallTestsImplementation(tdsLibs.ucar.cdmTestUtils)
  freshInstallTestsImplementation(tdsLibs.xmlunit.core)

  freshInstallTestsRuntimeOnly(tdsLibs.junit.platformLauncher)
  freshInstallTestsRuntimeOnly(tdsLibs.junit.jupiterEngine)
}

// without the "-parameters" compile option, we get failures like
// java.lang.IllegalArgumentException: Name for argument of type [java.lang.String] not specified,
// and parameter name information not available via reflection. Ensure that the compiler uses the
// '-parameters' flag. at
// org.springframework.web.method.annotation.AbstractNamedValueMethodArgumentResolver.updateNamedValueInfo(AbstractNamedValueMethodArgumentResolver.java:186) at
// radar server @RequestMapping(value = "**/{dataset}")
tasks.withType(JavaCompile::class.java).configureEach { options.compilerArgs.add("-parameters") }

/////////////////////
// SBOM generation //
/////////////////////

tasks.cyclonedxDirectBom {
  includeConfigs = listOf("runtimeClasspath")
  componentName = "thredds.war"
  group = "build"
  xmlOutput = downloadsDir.file("thredds-${project.version}-sbom.xml")
  jsonOutput = downloadsDir.file("thredds-${project.version}-sbom.json")
  dependsOn(tasks.war)
}

val tdsGcdmSbom =
  tasks.register<CyclonedxDirectTask>("tdsGcdmSbom") {
    componentName = "thredds-gcdm.war"
    group = "build"
    includeConfigs = listOf("gcdm")
    xmlOutput = downloadsDir.file("thredds-${project.version}-gcdm-sbom.xml")
    jsonOutput = downloadsDir.file("thredds-${project.version}-gcdm-sbom.json")
    dependsOn(warGcdm)
  }

tasks.cyclonedxBom { dependsOn(tdsGcdmSbom) }

/////////////////////
// GWT for Godiva3 //
/////////////////////

val gwtDir = layout.buildDirectory.dir("gwt").get().asFile
val extraDir = layout.buildDirectory.dir("extra").get().asFile

val compileGwt =
  tasks.register<JavaExec>("compileGwt") {
    group = "build"
    inputs.files(projectDir.resolve("src/main/resources/Godiva3.gwt.xml"))
    inputs.files(sourceSets.main.get().java.srcDirs)
    inputs.files(sourceSets.main.get().resources.srcDirs)
    outputs.dir(gwtDir)
    doFirst {
      if (!gwtDir.exists()) {
        file(gwtDir).mkdirs()
      }
    }
    mainClass.set("com.google.gwt.dev.Compiler")
    classpath(
      gwt,
      sourceSets.main
        .get()
        .runtimeClasspath, // For 'uk/ac/rdg/resc/godiva/Godiva.gwt.xml' in "edal-java"
      sourceSets.main.get().resources, // For Godiva3.gwt.xml in 'tds/src/main/resources'
    )
    args(
      listOf(
        "Godiva3", // The GWT module, from edal-godiva.
        "-war",
        gwtDir,
        "-logLevel",
        "WARN", // Only get log messages at level WARN or above. We don't want the spammy output.
        "-localWorkers",
        "2",
        "-compileReport",
        "-extra",
        extraDir,
      ),
    )
    maxHeapSize = "512M"
  }

///////////////////////////
// Configure thredds WAR //
///////////////////////////

tasks.war { archiveFileName = "thredds-${project.version}.war" }

// gcdm capable thredds.war
val warGcdm =
  tasks.register<War>("warGcdm") {
    // archiveClassifier.set("gcdm")
    setClasspath(gcdm - configurations.providedCompile.get())
    group = "build"
    dependsOn(tasks.war)
    archiveFileName = "thredds-${project.version}-gcdm.war"
  }

// common war configuration
val warTaskNames = listOf(tasks.war, warGcdm)

for (taskName in warTaskNames) {
  taskName {
    doFirst {
      classpath
        ?.find { it.name.contains("servlet-api") }
        ?.let { throw GradleException("Found a servlet-api JAR in the WAR classpath: ${it.name}") }
    }
    // Replace '$projectVersion' and '$buildTimestamp' placeholders with the correct values.
    // Currently, we only use those placeholders in tds.properties and README.txt.
    val iso8601Format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ")
    var buildProps =
      mapOf(
        Pair("projectVersion", project.version),
        Pair("buildTimestamp", iso8601Format.format(Date())),
      )

    // War CopySpec already includes everything in 'src/main/webapp', which tds.properties lives
    // within. So, the from() and into() methods aren't needed.
    filesMatching("**/tds.properties") { expand(buildProps) }

    from("README.txt") {
      into("docs")
      expand(buildProps)
    }

    dependsOn(compileGwt)
    from(gwtDir)
    destinationDirectory = downloadsDir
    manifest { manifest { attributes["Built-On"] = buildProps["buildTimestamp"] } }
  }
}

val copyWebappFilesForTests =
  tasks.register<Copy>("copyWebappFilesForTests") {
    from("src/main/webapp")
    from("src/main/webapp/WEB-INF/classes")
    into(sourceSets.test.get().java.destinationDirectory)
  }

tasks.processTestResources { dependsOn(copyWebappFilesForTests) }

////////////////////////////////////////
// integration tests and gretty tasks //
////////////////////////////////////////

// allow servlet container to be configured by setting a system property
var servletContainerName = System.getProperty("tds.test.gretty.container")

if (servletContainerName == null || servletContainerName.isEmpty()) {
  servletContainerName = "tomcat11"
}

val cleanTestContentRoot = layout.buildDirectory.dir("freshInstallTests").get().asFile
val cleanFreshInstallContentRoot =
  tasks.register("cleanFreshInstallContentRoot") {
    doFirst {
      // clean up any existing fresh installation files
      if (cleanTestContentRoot.exists()) {
        cleanTestContentRoot.deleteRecursively()
      }
      // ensure thredds home exists
      cleanTestContentRoot.mkdirs()
    }
  }

gretty {
  servletContainer = "$servletContainerName"
  httpsEnabled = true
  sslKeyStorePath = "$rootDir/gradle/gretty/tomcat/keystore"
  sslKeyStorePassword = "secret666"
  realmConfigFile = "$rootDir/gradle/gretty/tomcat/tomcat-users.xml"
  contextPath = "/thredds"
}

farms {
  farm(
    "FullConfig",
    delegateClosureOf<FarmExtension> {
      servletContainer = "$servletContainerName"
      systemProperty("tds.content.root.path", projectDir.resolve("src/test/content").absolutePath)
      httpPort = 8081
      System.getProperty("unidata.testdata.path")?.let {
        systemProperty("unidata.testdata.path", it)
      }
      System.getProperty("jna.library.path")?.let {
        systemProperty("jna.library.path", it)
      }
    },
  )
  farm(
    "FreshInstall",
    delegateClosureOf<FarmExtension> {
      servletContainer = "$servletContainerName"
      systemProperty("tds.content.root.path", cleanTestContentRoot.absolutePath)
      httpPort = 8081
    },
  )
}

val freshInstallTests =
  tasks.register<Test>("freshInstallTests") {
    description = "Runs fresh install tests."
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets["freshInstallTests"].output.classesDirs
    classpath = sourceSets["freshInstallTests"].runtimeClasspath
    dependsOn("farmBeforeIntegrationTestFreshInstall")
    dependsOn(cleanFreshInstallContentRoot)
    finalizedBy("farmAfterIntegrationTestFreshInstall")
    shouldRunAfter(tasks.test)
    systemProperty("tds.content.root.path", cleanTestContentRoot.absolutePath)
    // Use built-in Xalan XSLT instead of Saxon-HE.
    // This works around an error we were seeing in org.xmlunit.builder.DiffBuilder.build():
    //    java.lang.ClassCastException: net.sf.saxon.value.ObjectValue cannot be cast to
    // net.sf.saxon.om.NodeInfo
    //        ...
    //        at
    // thredds.tds.TestFreshTdsInstall.shouldReturnExpectedClientCatalog(TestFreshTdsInstall.java:72)
    // Saxon comes in through nciso-common - possibly look into replacing the use of saxon upstream
    systemProperty(
      "javax.xml.transform.TransformerFactory",
      "com.sun.org.apache.xalan.internal.xsltc.trax.TransformerFactoryImpl",
    )
  }

tasks.testAll.configure { dependsOn(freshInstallTests) }

val integrationTests =
  tasks.register<Test>("integrationTests") {
    description = "Runs integration tests."
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets["integrationTests"].output.classesDirs
    classpath = sourceSets["integrationTests"].runtimeClasspath
    dependsOn("farmBeforeIntegrationTestFullConfig")
    finalizedBy("farmAfterIntegrationTestFullConfig")
    shouldRunAfter(freshInstallTests)
    systemProperty("tds.content.root.path", projectDir.resolve("src/test/content").absolutePath)
  }

tasks.testAll.configure { dependsOn(integrationTests) }

project.afterEvaluate {
  tasks.findByName("farmBeforeIntegrationTestFreshInstall")?.dependsOn(cleanFreshInstallContentRoot)
}

// gretty 5.1.0's JacocoHelper proxy does not implement JavaForkOptions.getWorkingDirectory(),
// causing JacocoTaskExtension.getAsJvmArg() to throw a NullPointerException on gradle
// 9.9.4 (at least). Look into replacing gretty with testcontainers once docker support is
// figured out for the thredds-test-environment image.
//
tasks.withType<StartBaseTask>().configureEach { jacoco?.isEnabled = false }

tasks.test {
  useJUnitPlatform()
  systemProperty("tds.content.root.path", projectDir.resolve("src/test/content").absolutePath)
}

////////////////////////////////////////////////////////////
// prevent certain transitive dependencies from making it //
// onto the classpath of thredds.war                      //
////////////////////////////////////////////////////////////

configurations.all {
  // STAX is already included in Java 1.6+; no need for a third-party dependency.
  // check with:
  // ./gradlew -q tds:dependencyInsight --configuration runtimeClasspath --dependency stax-api
  exclude(group = "stax", module = "stax-api")
}

// "testRuntime" extends from "runtime", meaning that "testRuntime" will get the log4j dependencies
// declared in "runtime". However, we want logback-classic to be the logger during tests, so
// exclude all the log4j stuff.
configurations.testRuntimeOnly { exclude("org.apache.logging.log4j") }

val createChecksums =
  tasks.register("createChecksums") {
    group = "build"
    description = "Create .sha1, .sha256, and .md5 checksum files for the uber-jars."

    doLast {
      listOf("MD5", "SHA-1", "SHA-256").forEach { algorithm ->
        fileTree(downloadsDir) { include("thredds*.war", "thredds*.json", "thredds*.xml") }
          .forEach { jarFile ->
            MessageDigest.getInstance(algorithm)
              .let { md ->
                md.digest(file(jarFile).readBytes()).let {
                  BigInteger(1, it).toString(16).padStart(md.digestLength * 2, '0')
                }
              }
              .let { checksum ->
                downloadsDir
                  .file("${jarFile.name}.${algorithm.lowercase().replace("-", "")}")
                  .asFile
                  .writeText(checksum)
              }
          }
      }
    }
    dependsOn(tasks.cyclonedxBom, tasks.war)
  }

tasks.assemble { dependsOn(tasks.cyclonedxBom, createChecksums) }
