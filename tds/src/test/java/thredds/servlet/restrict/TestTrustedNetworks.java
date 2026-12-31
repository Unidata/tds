/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet.restrict;

import static com.google.common.truth.Truth.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import thredds.util.ThreddsConfigReader;

public class TestTrustedNetworks {
  private final ListAppender<ILoggingEvent> startupEvents = new ListAppender<>();
  private final ListAppender<ILoggingEvent> bypassEvents = new ListAppender<>();
  private final ListAppender<ILoggingEvent> classEvents = new ListAppender<>();
  private final Logger startupLogger = (Logger) LoggerFactory.getLogger("serverStartup");
  private final Logger bypassLogger = (Logger) LoggerFactory.getLogger(TrustedNetworks.BYPASS_LOGGER_NAME);
  private final Logger classLogger = (Logger) LoggerFactory.getLogger(TrustedNetworks.class);

  private Level startupLevel;
  private Level bypassLevel;
  private Level classLevel;

  @TempDir
  Path tempDir;

  // capture INFO and above from the loggers, without printing them to the console
  @BeforeEach
  public void attachAppenders() {
    startupLevel = startupLogger.getLevel();
    bypassLevel = bypassLogger.getLevel();
    classLevel = classLogger.getLevel();
    startupEvents.start();
    bypassEvents.start();
    classEvents.start();
    for (Logger logger : List.of(startupLogger, bypassLogger, classLogger)) {
      logger.setLevel(Level.INFO);
      logger.setAdditive(false);
    }
    startupLogger.addAppender(startupEvents);
    bypassLogger.addAppender(bypassEvents);
    classLogger.addAppender(classEvents);
  }

  @AfterEach
  public void detachAppenders() {
    startupLogger.detachAppender(startupEvents);
    bypassLogger.detachAppender(bypassEvents);
    classLogger.detachAppender(classEvents);
    startupLogger.setLevel(startupLevel);
    bypassLogger.setLevel(bypassLevel);
    classLogger.setLevel(classLevel);
    for (Logger logger : List.of(startupLogger, bypassLogger, classLogger))
      logger.setAdditive(true);
  }

  /** A {@code <RestrictedAccess>} element holding one {@code <trustedNetworks>} with these networks. */
  private static List<Element> xml(String networks) throws IOException, JDOMException {
    String doc = "<RestrictedAccess><trustedNetworks>" + networks + "</trustedNetworks></RestrictedAccess>";
    return List.of(new SAXBuilder().build(new StringReader(doc)).getRootElement());
  }

  private static TrustedNetworks configured(String networks) throws IOException, JDOMException {
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    trustedNetworks.configure(xml(networks));
    return trustedNetworks;
  }

  /** Configure from a threddsConfig.xml with this content, read as TdsInit reads it. */
  private TrustedNetworks configuredFromFile(String content) throws IOException {
    Path file = writeConfig(content);
    ThreddsConfigReader reader =
        new ThreddsConfigReader(file.toString(), org.slf4j.LoggerFactory.getLogger(TestTrustedNetworks.class));
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    trustedNetworks.configure(reader.getRootChildrenIgnoreCase(TrustedNetworks.CONFIG_ELEMENT));
    return trustedNetworks;
  }

  /** Write a threddsConfig.xml with this content, replacing any earlier one. */
  private Path writeConfig(String content) throws IOException {
    Path file = tempDir.resolve("threddsConfig.xml");
    Files.writeString(file, "<?xml version='1.0' encoding='UTF-8'?>\n<threddsConfig>" + content + "</threddsConfig>",
        StandardCharsets.UTF_8);
    return file;
  }

  private static String restrictedAccess(String networks) {
    return "<RestrictedAccess><trustedNetworks>" + networks + "</trustedNetworks></RestrictedAccess>";
  }

  private static MockHttpServletRequest from(String remoteAddr) {
    MockHttpServletRequest req = new MockHttpServletRequest("GET", "/thredds/fileServer/restricted/data.nc");
    req.setRemoteAddr(remoteAddr);
    return req;
  }

  /** Check and record, as DatasetManager does. */
  private static boolean permits(TrustedNetworks trustedNetworks, MockHttpServletRequest req,
      MockHttpServletResponse res, String... roles) {
    TrustedNetworks.Decision decision = trustedNetworks.check(req, List.of(roles));
    trustedNetworks.record(req, res, decision);
    return decision.isPermitted();
  }

  private static boolean permits(TrustedNetworks trustedNetworks, MockHttpServletRequest req, String... roles) {
    return permits(trustedNetworks, req, null, roles);
  }

  private List<String> messages(ListAppender<ILoggingEvent> appender, Level level) {
    return appender.list.stream().filter(e -> e.getLevel() == level).map(ILoggingEvent::getFormattedMessage)
        .collect(Collectors.toList());
  }

  private void assertDisabledWithError(TrustedNetworks trustedNetworks) {
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(trustedNetworks.getRangesByRole()).isEmpty();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors).isNotEmpty();
    assertThat(errors.get(errors.size() - 1)).startsWith("TrustedNetworks DISABLED");
  }

  //////////////////////////////////////////////////////////////////////////////
  // configuration

  @Test
  public void disabledWhenNotConfigured() {
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    assertThat(trustedNetworks.configure(null)).isFalse();
    assertThat(trustedNetworks.configure(Collections.emptyList())).isFalse();
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(permits(trustedNetworks, from("127.0.0.1"), new MockHttpServletResponse(), "role")).isFalse();
    assertThat(startupEvents.list).isEmpty();
  }

  @Test
  public void disabledWhenEmpty() throws Exception {
    TrustedNetworks trustedNetworks = configured("");
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(messages(startupEvents, Level.WARN)).hasSize(1);
  }

  @Test
  public void disabledWhenRestrictedAccessIsEmpty() throws Exception {
    TrustedNetworks trustedNetworks = configuredFromFile("<RestrictedAccess/>");
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(messages(startupEvents, Level.WARN)).hasSize(1);
    assertThat(messages(startupEvents, Level.ERROR)).isEmpty();
  }

  @Test
  public void readsConfigurationFile() throws Exception {
    TrustedNetworks trustedNetworks = configuredFromFile("<catalogRoot>catalog.xml</catalogRoot>"
        + "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"
        + "</RestrictedAccess>");
    assertThat(trustedNetworks.isEnabled()).isTrue();
    assertThat(trustedNetworks.getRangesByRole()).containsExactly("metarDatasets",
        List.of(CidrRange.parse("10.20.0.0/16")));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      // repeated container elements
      "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"
          + "</RestrictedAccess><RestrictedAccess/>",
      "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"
          + "<trustedNetworks><network cidr='10.30.0.0/16' role='metarDatasets'/></trustedNetworks></RestrictedAccess>",
      // names that differ only in case
      "<restrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"
          + "</restrictedAccess>",
      "<RestrictedAccess><TrustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></TrustedNetworks>"
          + "</RestrictedAccess>",
      // misspelled or unexpected children of RestrictedAccess, next to a good block
      "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"
          + "<trustedNetwork><network cidr='10.30.0.0/16' role='metarDatasets'/></trustedNetwork></RestrictedAccess>",
      "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"
          + "<allowBrowsers>true</allowBrowsers></RestrictedAccess>",
      // unexpected attribute or text on RestrictedAccess
      "<RestrictedAccess enabled='true'><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>"
          + "</trustedNetworks></RestrictedAccess>",
      "<RestrictedAccess>10.30.0.0/16<trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>"
          + "</trustedNetworks></RestrictedAccess>",
      // unexpected element or text in trustedNetworks: might be a setting this version doesn't know
      "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>"
          + "<netwrok role='metarDatasets'>10.30.0.0/16</netwrok></trustedNetworks></RestrictedAccess>",
      "<RestrictedAccess><trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>"
          + "<requireSecure>true</requireSecure></trustedNetworks></RestrictedAccess>",
      "<RestrictedAccess><trustedNetworks>10.30.0.0/16<network cidr='10.20.0.0/16' role='metarDatasets'/>"
          + "</trustedNetworks></RestrictedAccess>",})
  public void containerMistakesDisableEverything(String content) throws Exception {
    assertDisabledWithError(configuredFromFile(content));
  }

  @Test
  public void misspelledTopLevelElementIsNotRecognized() throws Exception {
    // cannot be told apart from an unrelated element; fails closed without a message
    TrustedNetworks trustedNetworks = configuredFromFile("<RestrictedAcess><trustedNetworks>"
        + "<network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks></RestrictedAcess>");
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(startupEvents.list).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      // one bad entry, next to a good one, is skipped; the good one still applies
      "<network cidr='10.30.0.0/16'/>", // no role
      "<network cidr='10.30.0.0/16' role=''/>", "<network cidr='10.30.0.0/16' role=' metarDatasets'/>",
      "<network cidr='10.30.0.1/16' role='metarDatasets'/>", // host bits
      "<network cidr='tds.example.edu' role='metarDatasets'/>", "<network cidr='' role='metarDatasets'/>",
      "<network cidr='0.0.0.0/0' role='metarDatasets'/>", "<network cidr='::/0' role='metarDatasets'/>",
      "<network cidr='10.0.0.0/7' role='metarDatasets'/>", // broader than the minimum
      "<network cidr='2001:db8::/47' role='metarDatasets'/>", // broader than the minimum
      "<network cidr='2001:db8::/32' role='metarDatasets'/>", // broader than the minimum
      "<network cidr='10.30.0.0/16' role='metarDatasets' allRoles='true'/>", // unknown attribute
      "<network cidr='10.30.0.0/16' role='metarDatasets' requireSecure='true'/>", // unknown attribute
      "<network cidr='10.30.0.0/16' role='metarDatasets'><x/></network>", // unknown element
      "<network cidr='10.30.0.0/16'><role>metarDatasets</role><roles>x</roles></network>", // unknown element
      "<network role='metarDatasets'>10.30.0.0/16</network>", // the earlier layout: range in the text
      "<network role='metarDatasets'/>", // no range
      "<network cidr='10.30.0.0/16' role='metarDatasets'>10.30.0.0/16</network>", // text
      "<network cidr=' 10.30.0.0/16' role='metarDatasets'/>", // spaces around the range
      "<network cidr='10.30.0.0/16' role='metarDatasets'><role>metarDatasets</role></network>", // role given both ways
      "<network cidr='10.30.0.0/16'><role>  </role></network>", // empty role element
      "<network cidr='10.30.0.0/16'><role>metarDatasets</role><role/></network>", // one empty role among others
      "<network cidr='10.30.0.0/16'><role x='1'>metarDatasets</role></network>", // attribute on a role
      "<network cidr='10.30.0.0/16'><role><x/>metarDatasets</role></network>", // element in a role
  })
  public void invalidEntryIsSkipped(String bad) throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>" + bad);

    assertThat(trustedNetworks.isEnabled()).isTrue();
    assertThat(trustedNetworks.getRangesByRole()).containsExactly("metarDatasets",
        List.of(CidrRange.parse("10.20.0.0/16")));
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    // the whole entry is left out, not just the part that is wrong
    assertThat(permits(trustedNetworks, from("10.30.3.4"), "metarDatasets")).isFalse();

    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors).hasSize(1);
    assertThat(errors.get(0))
        .startsWith("TrustedNetworks: skipping invalid entry in RestrictedAccess.trustedNetworks: <");
    assertThat(messages(startupEvents, Level.INFO))
        .contains("TrustedNetworks ENABLED: role=metarDatasets ranges=[10.20.0.0/16]");
    List<String> warnings = messages(startupEvents, Level.WARN);
    assertThat(warnings).hasSize(1);
    assertThat(warnings.get(0)).startsWith("TrustedNetworks ENABLED with 1 invalid entry skipped");
  }

  @Test
  public void eachInvalidEntryIsReportedOnceWithEveryProblem() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>"
        + "<network cidr='10.30.0.1/16' allRoles='true'/><network cidr='10.0.0.0/7' role='r'/>");

    assertThat(trustedNetworks.getRangesByRole()).containsExactly("metarDatasets",
        List.of(CidrRange.parse("10.20.0.0/16")));
    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors).hasSize(2);
    assertThat(errors.get(0)).contains("<network cidr=\"10.30.0.1/16\" allRoles=\"true\"/>");
    assertThat(errors.get(0)).contains("unexpected attribute 'allRoles'");
    assertThat(errors.get(0)).contains("a role is required");
    assertThat(errors.get(0)).contains("host bits set");
    assertThat(errors.get(1)).contains("<network cidr=\"10.0.0.0/7\" role=\"r\"/>");
    assertThat(errors.get(1)).contains("broader than the allowed minimum /8");
    assertThat(messages(startupEvents, Level.WARN))
        .containsExactly("TrustedNetworks ENABLED with 2 invalid entries skipped; see the errors above. See "
            + TrustedNetworks.DOCS_URL);
  }

  @Test
  public void disabledWhenEveryEntryIsInvalid() throws Exception {
    TrustedNetworks trustedNetworks =
        configured("<network cidr='10.30.0.1/16' role='metarDatasets'/><network cidr='10.20.0.0/16'/>");
    assertThat(trustedNetworks.isEnabled()).isFalse();
    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors).hasSize(3);
    assertThat(errors.get(2)).startsWith("TrustedNetworks DISABLED: every entry");
    assertThat(messages(startupEvents, Level.INFO)).isEmpty();
  }

  @Test
  public void structuralProblemAlsoReportsInvalidEntries() throws Exception {
    TrustedNetworks trustedNetworks = configuredFromFile("<RestrictedAccess><trustedNetworks>"
        + "<network cidr='10.20.0.0/16' role='metarDatasets'/><network cidr='10.30.0.1/16' role='metarDatasets'/>"
        + "</trustedNetworks></RestrictedAccess><restrictedAccess/>");
    assertDisabledWithError(trustedNetworks);
    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors.stream().filter(e -> e.contains("invalid entry") && e.contains("10.30.0.1/16")).count())
        .isEqualTo(1);
    assertThat(errors.get(errors.size() - 1)).contains("problems with the structure");
  }

  @Test
  public void unknownAttributeOnContainerDisablesEverything() throws Exception {
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    List<Element> elems = xml("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    elems.get(0).getChild("trustedNetworks").setAttribute("enabled", "true");
    assertThat(trustedNetworks.configure(elems)).isFalse();
  }

  @Test
  public void minimumPrefixesAreAllowed() throws Exception {
    TrustedNetworks trustedNetworks =
        configured("<network cidr='10.0.0.0/8' role='r'/><network cidr='2001:db8:42::/48' role='r'/>");
    assertThat(trustedNetworks.isEnabled()).isTrue();
  }

  @Test
  public void warnsAboutSharedRanges() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='127.0.0.1/32' role='r'/>"
        + "<network cidr='100.64.0.0/16' role='r'/><network cidr='10.20.0.0/16' role='r'/>");
    assertThat(trustedNetworks.isEnabled()).isTrue();
    List<String> warnings = messages(startupEvents, Level.WARN);
    assertThat(warnings).hasSize(2);
    assertThat(warnings.get(0)).contains("127.0.0.1/32");
    assertThat(warnings.get(1)).contains("100.64.0.0/16");
  }

  @Test
  public void duplicatesAreListedOnce() throws Exception {
    TrustedNetworks trustedNetworks =
        configured("<network cidr='10.20.0.0/16' role='r'/><network cidr='10.20.0.0/16' role='r'/>");
    assertThat(trustedNetworks.getRangesByRole().get("r")).hasSize(1);
  }

  @Test
  public void entryWithSeveralRolesTrustsTheRangeForEachRole() throws Exception {
    TrustedNetworks trustedNetworks =
        configured("<network cidr='10.20.0.0/16'><role>metarDatasets</role><role>fieldProject</role></network>"
            + "<network cidr='192.168.50.0/24' role='metarDatasets'/>");

    assertThat(trustedNetworks.getRangesByRole())
        .containsExactly("metarDatasets", List.of(CidrRange.parse("10.20.0.0/16"), CidrRange.parse("192.168.50.0/24")),
            "fieldProject", List.of(CidrRange.parse("10.20.0.0/16")))
        .inOrder();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "fieldProject")).isTrue();
    // a dataset that needs both roles
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets", "fieldProject")).isTrue();
    // the other range is trusted only for its own role
    assertThat(permits(trustedNetworks, from("192.168.50.7"), "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, from("192.168.50.7"), "metarDatasets", "fieldProject")).isFalse();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "tiggeData")).isFalse();
    assertThat(messages(startupEvents, Level.INFO)).containsAtLeast(
        "TrustedNetworks ENABLED: role=metarDatasets ranges=[10.20.0.0/16, 192.168.50.0/24]",
        "TrustedNetworks ENABLED: role=fieldProject ranges=[10.20.0.0/16]");
    assertThat(messages(startupEvents, Level.WARN)).isEmpty();
    assertThat(messages(startupEvents, Level.ERROR)).isEmpty();
  }

  @Test
  public void roleElementIsReadWithoutSurroundingWhitespace() throws Exception {
    TrustedNetworks trustedNetworks = configured(
        "<network cidr='10.20.0.0/16'>\n  <role>\n    cn=Field Project,ou=groups,dc=example\n  </role>\n</network>");
    // spaces inside the name are kept, and a comma does not separate roles
    assertThat(trustedNetworks.getRangesByRole()).containsExactly("cn=Field Project,ou=groups,dc=example",
        List.of(CidrRange.parse("10.20.0.0/16")));
    assertThat(messages(startupEvents, Level.WARN)).isEmpty();
  }

  @Test
  public void roleAttributeWithACommaIsOneRoleAndWarned() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets,fieldProject'/>");

    assertThat(trustedNetworks.getRangesByRole()).containsExactly("metarDatasets,fieldProject",
        List.of(CidrRange.parse("10.20.0.0/16")));
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets,fieldProject")).isTrue();
    List<String> warnings = messages(startupEvents, Level.WARN);
    assertThat(warnings).hasSize(1);
    assertThat(warnings.get(0)).isEqualTo("TrustedNetworks: in RestrictedAccess.trustedNetworks: "
        + "<network cidr=\"10.20.0.0/16\" role=\"metarDatasets,fieldProject\"/>: 'metarDatasets,fieldProject' is read as one "
        + "role; to trust this range for several roles, list each in a <role> element");
  }

  @Test
  public void roleListedTwiceInAnEntryIsWarnedAndCountedOnce() throws Exception {
    TrustedNetworks trustedNetworks =
        configured("<network cidr='10.20.0.0/16'><role>metarDatasets</role><role> metarDatasets </role></network>");

    assertThat(trustedNetworks.getRangesByRole()).containsExactly("metarDatasets",
        List.of(CidrRange.parse("10.20.0.0/16")));
    List<String> warnings = messages(startupEvents, Level.WARN);
    assertThat(warnings).hasSize(1);
    assertThat(warnings.get(0)).endsWith(": role 'metarDatasets' is listed more than once");
  }

  @Test
  public void earlierLayoutIsSkippedWithTheNewLayoutSuggested() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network role='metarDatasets'>10.20.0.0/16</network>");

    assertThat(trustedNetworks.isEnabled()).isFalse();
    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors.get(0)).isEqualTo("TrustedNetworks: skipping invalid entry in RestrictedAccess.trustedNetworks: "
        + "<network role=\"metarDatasets\">10.20.0.0/16</network>: the range goes in the 'cidr' attribute, not in the "
        + "text: write <network cidr=\"10.20.0.0/16\" role=\"metarDatasets\"/>");
  }

  @Test
  public void everyProblemWithTheRolesIsReported() throws Exception {
    configured("<network cidr='10.20.0.0/16' role='r'><role x='1'/><other/></network>");

    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors.get(0)).contains(
        "<network cidr=\"10.20.0.0/16\" role=\"r\"><role x=\"1\"/><other/></network>: <role> must not have attributes; "
            + "a <role> element is empty; unexpected element <other>; only <role> is allowed; give the role as the "
            + "'role' attribute or as <role> elements, not both");
  }

  @Test
  public void reconfiguringReplacesTheOldConfiguration() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='r'/>");
    assertThat(trustedNetworks.configure(null)).isFalse();
    assertThat(permits(trustedNetworks, from("10.20.0.1"), "r")).isFalse();
  }

  //////////////////////////////////////////////////////////////////////////////
  // addresses and roles

  @Test
  public void permitsListedNetworkForItsRole() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>"
        + "<network cidr='2001:db8:42::/48' role='metarDatasets'/>");
    assertThat(trustedNetworks.isEnabled()).isTrue();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, from("2001:db8:42::9"), "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, from("::ffff:10.20.3.4"), "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, from("10.21.3.4"), "metarDatasets")).isFalse();
    assertThat(permits(trustedNetworks, from("2001:db8:43::9"), "metarDatasets")).isFalse();
    assertThat(messages(startupEvents, Level.INFO))
        .contains("TrustedNetworks ENABLED: role=metarDatasets ranges=[10.20.0.0/16, 2001:db8:42::/48]");
  }

  @Test
  public void rangeOnlyOpensItsOwnRole() throws Exception {
    TrustedNetworks trustedNetworks = configured(
        "<network cidr='192.168.50.0/24' role='internalModelRuns'/><network cidr='10.20.0.0/16' role='metarDatasets'/>");
    assertThat(permits(trustedNetworks, from("192.168.50.1"), "internalModelRuns")).isTrue();
    assertThat(permits(trustedNetworks, from("192.168.50.1"), "metarDatasets")).isFalse();
    assertThat(permits(trustedNetworks, from("10.20.0.1"), "internalModelRuns")).isFalse();
    assertThat(permits(trustedNetworks, from("192.168.50.1"), "unlistedRole")).isFalse();
    assertThat(trustedNetworks.check(from("192.168.50.1"), Collections.singletonList(null)).isPermitted()).isFalse();
    assertThat(trustedNetworks.check(from("192.168.50.1"), Collections.emptyList()).isPermitted()).isFalse();
  }

  @Test
  public void rolesAreCaseSensitive() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metardatasets'/>");
    assertThat(permits(trustedNetworks, from("10.20.0.1"), "metarDatasets")).isFalse();
  }

  @Test
  public void everyRoleMustBeTrusted() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='A'/>"
        + "<network cidr='10.20.3.0/24' role='B'/><network cidr='192.168.50.0/24' role='C'/>");

    // trusted for A only
    MockHttpServletRequest req = from("10.20.9.9");
    MockHttpServletResponse res = new MockHttpServletResponse();
    assertThat(permits(trustedNetworks, req, res, "A", "B")).isFalse();
    assertThat(req.getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isNull();
    assertThat(res.getHeader("Cache-Control")).isNull();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "A", "C")).isFalse();
    assertThat(bypassEvents.list).isEmpty();

    // trusted for both: one log line naming both
    req = from("10.20.3.4");
    assertThat(permits(trustedNetworks, req, res, "A", "B")).isTrue();
    assertThat(req.getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isEqualTo("A,B");
    assertThat(res.getHeader("Cache-Control")).isEqualTo("private");
    assertThat(messages(bypassEvents, Level.INFO)).containsExactly(
        "remote=10.20.3.4 role=A,B range=10.20.0.0/16,10.20.3.0/24 path=/thredds/fileServer/restricted/data.nc");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "not-an-ip", "localhost", "10.20.0", "10.20.0.1.5"})
  public void unparseableRemoteAddressIsRefused(String remoteAddr) throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    assertThat(permits(trustedNetworks, from(remoteAddr), "metarDatasets")).isFalse();
  }

  @Test
  public void remoteAddressForms() {
    assertThat(TrustedNetworks.parseRemoteAddress("0:0:0:0:0:0:0:1").getHostAddress()).isEqualTo("0:0:0:0:0:0:0:1");
    assertThat(TrustedNetworks.parseRemoteAddress("[::1]").getHostAddress()).isEqualTo("0:0:0:0:0:0:0:1");
    assertThat(TrustedNetworks.parseRemoteAddress("fe80::1%eth0")).isNotNull();
    assertThat(TrustedNetworks.parseRemoteAddress(null)).isNull();
  }

  //////////////////////////////////////////////////////////////////////////////
  // what a request let through leaves behind

  @Test
  public void bypassMarksRequestAndResponseButCreatesNoSession() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.20.3.4");
    req.setQueryString("a=b");
    MockHttpServletResponse res = new MockHttpServletResponse();

    assertThat(permits(trustedNetworks, req, res, "metarDatasets")).isTrue();

    assertThat(req.getSession(false)).isNull();
    assertThat(req.getUserPrincipal()).isNull();
    assertThat(res.getCookies()).isEmpty();
    assertThat(res.getHeader("Cache-Control")).isEqualTo("private");
    assertThat(req.getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isEqualTo("metarDatasets");
    assertThat(messages(bypassEvents, Level.INFO)).containsExactly(
        "remote=10.20.3.4 role=metarDatasets range=10.20.0.0/16 path=/thredds/fileServer/restricted/data.nc?a=b");
  }

  @Test
  public void checkChangesNothing() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.20.3.4");
    MockHttpServletResponse res = new MockHttpServletResponse();

    TrustedNetworks.Decision decision = trustedNetworks.check(req, List.of("metarDatasets"));

    assertThat(decision.isPermitted()).isTrue();
    assertThat(decision.getRangeByRole()).containsExactly("metarDatasets", CidrRange.parse("10.20.0.0/16"));
    assertThat(req.getAttributeNames().hasMoreElements()).isFalse();
    assertThat(req.getSession(false)).isNull();
    assertThat(res.getHeaderNames()).isEmpty();
    assertThat(bypassEvents.list).isEmpty();
    assertThat(classEvents.list).isEmpty();
  }

  @Test
  public void repeatedCheckOfSameRequestIsLoggedOnce() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.20.3.4");
    assertThat(permits(trustedNetworks, req, "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, req, "metarDatasets")).isTrue();
    assertThat(messages(bypassEvents, Level.INFO)).hasSize(1);
  }

  @Test
  public void refusalChangesNothing() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.99.3.4");
    MockHttpServletResponse res = new MockHttpServletResponse();

    assertThat(permits(trustedNetworks, req, res, "metarDatasets")).isFalse();

    assertThat(req.getSession(false)).isNull();
    assertThat(res.getHeader("Cache-Control")).isNull();
    assertThat(req.getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isNull();
    assertThat(bypassEvents.list).isEmpty();
    assertThat(classEvents.list).isEmpty();
  }

  //////////////////////////////////////////////////////////////////////////////
  // web browsers

  @ParameterizedTest
  @ValueSource(strings = {"Sec-Fetch-Site", "Sec-Fetch-Mode", "Sec-Fetch-Dest", "Sec-Fetch-User", "sec-fetch-site",
      "SEC-FETCH-STORAGE-ACCESS", "Origin", "origin"})
  public void browserRequestIsRefused(String header) throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.20.3.4");
    req.addHeader(header, "x");
    MockHttpServletResponse res = new MockHttpServletResponse();

    TrustedNetworks.Decision decision = trustedNetworks.check(req, List.of("metarDatasets"));
    assertThat(decision.isPermitted()).isFalse();
    assertThat(decision.isBrowserRefusal()).isTrue();

    // recording it twice, as some services check a request twice, logs it once and marks nothing
    trustedNetworks.record(req, res, decision);
    trustedNetworks.record(req, res, trustedNetworks.check(req, List.of("metarDatasets")));

    assertThat(req.getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isNull();
    assertThat(res.getHeader("Cache-Control")).isNull();
    assertThat(req.getSession(false)).isNull();
    assertThat(bypassEvents.list).isEmpty();
    List<String> info = messages(classEvents, Level.INFO);
    assertThat(info).hasSize(1);
    assertThat(info.get(0)).contains(header);
    assertThat(info.get(0)).contains("remote=10.20.3.4 role=metarDatasets path=/thredds/fileServer/restricted/data.nc");
  }

  @Test
  public void originNullIsABrowser() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.20.3.4");
    req.addHeader("Origin", "null");
    assertThat(permits(trustedNetworks, req, "metarDatasets")).isFalse();
  }

  @Test
  public void browserRequestFromUntrustedAddressIsNotLogged() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.99.3.4");
    req.addHeader("Origin", "https://example.com");
    TrustedNetworks.Decision decision = trustedNetworks.check(req, List.of("metarDatasets"));
    assertThat(decision.isBrowserRefusal()).isFalse();
    trustedNetworks.record(req, null, decision);
    assertThat(classEvents.list).isEmpty();
  }

  @Test
  public void otherHeadersDoNotMakeABrowser() throws Exception {
    TrustedNetworks trustedNetworks = configured("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    MockHttpServletRequest req = from("10.20.3.4");
    req.addHeader("User-Agent", "Mozilla/5.0");
    req.addHeader("Referer", "https://example.com/");
    req.addHeader("Sec-CH-UA", "\"Chromium\";v=\"140\"");
    req.addHeader("X-Origin", "x");
    assertThat(permits(trustedNetworks, req, "metarDatasets")).isTrue();
  }

  //////////////////////////////////////////////////////////////////////////////
  // reloading

  private static final String BY = "user=admin remote=192.0.2.1";

  @Test
  public void reloadAddsAndRemovesRanges() throws Exception {
    TrustedNetworks trustedNetworks =
        configuredFromFile(restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>"));
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    startupEvents.list.clear();

    Path file = writeConfig(restrictedAccess(
        "<network cidr='10.30.0.0/16' role='metarDatasets'/>" + "<network cidr='192.168.0.0/24' role='other'/>"));
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(file.toFile(), tempDir.toFile(), BY);

    assertThat(result.enabled()).isTrue();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
    assertThat(permits(trustedNetworks, from("10.30.3.4"), "metarDatasets")).isTrue();
    assertThat(permits(trustedNetworks, from("192.168.0.9"), "other")).isTrue();
    assertThat(result.changes()).containsExactly("role=metarDatasets added=[10.30.0.0/16] removed=[10.20.0.0/16]",
        "role=other added=[192.168.0.0/24] removed=[]").inOrder();
    assertThat(result.messages()).contains("INFO TrustedNetworks ENABLED: role=metarDatasets ranges=[10.30.0.0/16]");

    // messages go to this class's log, not the startup log; what changed goes to the bypass log
    assertThat(startupEvents.list).isEmpty();
    assertThat(messages(classEvents, Level.INFO)).contains("TrustedNetworks: reloading " + file + " (" + BY + ")");
    assertThat(messages(classEvents, Level.INFO))
        .contains("TrustedNetworks ENABLED: role=metarDatasets ranges=[10.30.0.0/16]");
    assertThat(messages(bypassEvents, Level.INFO)).containsAtLeast("configuration reloaded (" + BY + "): ENABLED",
        "configuration change: role=metarDatasets added=[10.30.0.0/16] removed=[10.20.0.0/16]",
        "configuration change: role=other added=[192.168.0.0/24] removed=[]").inOrder();

    String text = result.toText();
    assertThat(text).startsWith("TrustedNetworks ENABLED\n");
    assertThat(text).contains("Changes:\n  role=metarDatasets added=[10.30.0.0/16] removed=[10.20.0.0/16]\n");
  }

  @Test
  public void reloadWithoutChangesReportsNone() throws Exception {
    String content = restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    TrustedNetworks trustedNetworks = configuredFromFile(content);
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(writeConfig(content).toFile(), tempDir.toFile(), BY);
    assertThat(result.enabled()).isTrue();
    assertThat(result.changes()).containsExactly("none");
    assertThat(messages(bypassEvents, Level.INFO)).contains("configuration change: none");
  }

  @Test
  public void reloadCanEnableAFeatureThatWasOff() throws Exception {
    TrustedNetworks trustedNetworks = configuredFromFile("<catalogRoot>catalog.xml</catalogRoot>");
    assertThat(trustedNetworks.isEnabled()).isFalse();
    Path file = writeConfig(restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>"));
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(file.toFile(), tempDir.toFile(), BY);
    assertThat(result.enabled()).isTrue();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    assertThat(result.changes()).containsExactly("role=metarDatasets added=[10.20.0.0/16] removed=[]");
  }

  @Test
  public void reloadSkipsAnInvalidEntryAsAtStartup() throws Exception {
    TrustedNetworks trustedNetworks =
        configuredFromFile(restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>"));
    Path file = writeConfig(restrictedAccess(
        "<network cidr='10.20.0.0/16' role='metarDatasets'/>" + "<network cidr='10.30.0.0/7' role='metarDatasets'/>"));
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(file.toFile(), tempDir.toFile(), BY);

    assertThat(result.enabled()).isTrue();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    assertThat(result.changes()).containsExactly("none");
    assertThat(
        result.messages().stream().filter(m -> m.startsWith("ERROR TrustedNetworks: skipping invalid entry")).count())
        .isEqualTo(1);
    assertThat(result.messages().stream().anyMatch(m -> m.startsWith("WARN TrustedNetworks ENABLED with 1 invalid")))
        .isTrue();
    assertThat(messages(classEvents, Level.ERROR)).hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      // a problem with the structure
      "<RestrictedAccess><trustedNetworks><network cidr='10.30.0.0/16' role='metarDatasets'/></trustedNetworks>"
          + "<trustedNetworks/></RestrictedAccess>",
      // every entry is invalid
      "<RestrictedAccess><trustedNetworks><network cidr='10.30.0.0/16'/></trustedNetworks></RestrictedAccess>",
      // not well-formed XML
      "<RestrictedAccess><trustedNetworks><network cidr='10.30.0.0/16' role='metarDatasets'/></RestrictedAccess>"})
  public void reloadWithAnErrorDisablesAsAtStartup(String content) throws Exception {
    TrustedNetworks trustedNetworks =
        configuredFromFile(restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>"));
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(writeConfig(content).toFile(), tempDir.toFile(), BY);

    assertThat(result.enabled()).isFalse();
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
    assertThat(permits(trustedNetworks, from("10.30.3.4"), "metarDatasets")).isFalse();
    List<String> messages = result.messages();
    assertThat(messages.get(messages.size() - 1)).startsWith("ERROR TrustedNetworks DISABLED");
    assertThat(result.changes()).containsExactly("role=metarDatasets added=[] removed=[10.20.0.0/16]");
    assertThat(result.toText()).startsWith("TrustedNetworks DISABLED\n");
    assertThat(messages(bypassEvents, Level.INFO)).contains("configuration reloaded (" + BY + "): DISABLED");
  }

  @Test
  public void reloadOfMissingFileDisables() throws Exception {
    TrustedNetworks trustedNetworks =
        configuredFromFile(restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>"));
    TrustedNetworks.ReloadResult result =
        trustedNetworks.reload(tempDir.resolve("missing.xml").toFile(), tempDir.toFile(), BY);
    assertThat(result.enabled()).isFalse();
    assertThat(result.messages()).hasSize(1);
    assertThat(result.messages().get(0)).contains("does not exist");
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
  }

  @Test
  public void reloadWithoutRestrictedAccessDisables() throws Exception {
    TrustedNetworks trustedNetworks =
        configuredFromFile(restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>"));
    Path file = writeConfig("<catalogRoot>catalog.xml</catalogRoot>");
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(file.toFile(), tempDir.toFile(), BY);
    assertThat(result.enabled()).isFalse();
    assertThat(result.messages())
        .containsExactly("INFO TrustedNetworks DISABLED: RestrictedAccess.trustedNetworks is not configured");
    assertThat(result.changes()).containsExactly("role=metarDatasets added=[] removed=[10.20.0.0/16]");
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
  }

  @Test
  public void reloadLeavesNoMomentWithoutTheConfiguration() throws Exception {
    String content = restrictedAccess("<network cidr='10.20.0.0/16' role='metarDatasets'/>");
    TrustedNetworks trustedNetworks = configuredFromFile(content);
    Path file = writeConfig(content);
    bypassLogger.setLevel(Level.WARN);
    classLogger.setLevel(Level.WARN);

    AtomicBoolean done = new AtomicBoolean();
    AtomicInteger refused = new AtomicInteger();
    AtomicInteger checked = new AtomicInteger();
    Thread checker = new Thread(() -> {
      MockHttpServletRequest req = from("10.20.3.4");
      while (!done.get()) {
        if (!trustedNetworks.check(req, List.of("metarDatasets")).isPermitted())
          refused.incrementAndGet();
        checked.incrementAndGet();
      }
    });
    checker.start();
    try {
      for (int i = 0; i < 200; i++)
        assertThat(trustedNetworks.reload(file.toFile(), tempDir.toFile(), BY).enabled()).isTrue();
    } finally {
      done.set(true);
      checker.join();
    }
    assertThat(checked.get()).isGreaterThan(0);
    assertThat(refused.get()).isEqualTo(0);
  }

  //////////////////////////////////////////////////////////////////////////////
  // a file of networks

  private static final String NETWORKS = "<trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>"
      + "<network cidr='2001:db8:42::/48' role='metarDatasets'/></trustedNetworks>";

  /** Write a file under the temporary directory, creating its parent directories. */
  private Path writeFile(String relativePath, String content) throws IOException {
    Path file = tempDir.resolve(relativePath);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
    return file;
  }

  /** Configure from a threddsConfig.xml whose trustedNetworks names this file, with the temp dir as content dir. */
  private TrustedNetworks configuredWithFile(String fileRef) throws IOException {
    Path config = writeConfig("<RestrictedAccess><trustedNetworks file='" + fileRef + "'/></RestrictedAccess>");
    ThreddsConfigReader reader =
        new ThreddsConfigReader(config.toString(), org.slf4j.LoggerFactory.getLogger(TestTrustedNetworks.class));
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    trustedNetworks.configure(reader.getRootChildrenIgnoreCase(TrustedNetworks.CONFIG_ELEMENT), tempDir.toFile());
    return trustedNetworks;
  }

  private void assertDisabledWithErrorContaining(TrustedNetworks trustedNetworks, String fragment) {
    assertDisabledWithError(trustedNetworks);
    assertThat(messages(startupEvents, Level.ERROR).stream().anyMatch(m -> m.contains(fragment))).isTrue();
  }

  @Test
  public void networksCanBeInAFileOfTheirOwn() throws Exception {
    Path file = writeFile("private/networks.xml", NETWORKS);
    TrustedNetworks trustedNetworks = configuredWithFile("private/networks.xml");

    assertThat(trustedNetworks.isEnabled()).isTrue();
    assertThat(trustedNetworks.getRangesByRole()).containsExactly("metarDatasets",
        List.of(CidrRange.parse("10.20.0.0/16"), CidrRange.parse("2001:db8:42::/48")));
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
    assertThat(messages(startupEvents, Level.INFO)).contains("TrustedNetworks: networks read from " + file);
    assertThat(messages(startupEvents, Level.ERROR)).isEmpty();
  }

  @Test
  public void absolutePathNeedsNoContentDirectory() throws Exception {
    Path file = writeFile("elsewhere/networks.xml", NETWORKS);
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    assertThat(trustedNetworks.configure(xmlWithFile(file.toString()), null)).isTrue();
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isTrue();
  }

  @Test
  public void relativePathNeedsAContentDirectory() throws Exception {
    writeFile("networks.xml", NETWORKS);
    TrustedNetworks trustedNetworks = new TrustedNetworks();
    assertThat(trustedNetworks.configure(xmlWithFile("networks.xml"), null)).isFalse();
    assertDisabledWithErrorContaining(trustedNetworks, "is a relative path, but the content directory is not known");
  }

  /** A {@code <RestrictedAccess>} element whose trustedNetworks names this file. */
  private static List<Element> xmlWithFile(String fileRef) throws IOException, JDOMException {
    Element trustedNetworks = new Element("trustedNetworks").setAttribute("file", fileRef);
    return List.of(new Element("RestrictedAccess").addContent(trustedNetworks));
  }

  @Test
  public void fileAndEntriesTogetherDisableEverything() throws Exception {
    writeFile("networks.xml", NETWORKS);
    TrustedNetworks trustedNetworks =
        configuredFromFile("<RestrictedAccess><trustedNetworks file='" + tempDir.resolve("networks.xml")
            + "'><network cidr='10.30.0.0/16' role='metarDatasets'/>" + "</trustedNetworks></RestrictedAccess>");
    assertDisabledWithErrorContaining(trustedNetworks, "list the networks either in the file or here, not both");
  }

  @Test
  public void emptyFileAttributeDisablesEverything() throws Exception {
    assertDisabledWithErrorContaining(configuredWithFile(" "), "attribute on <trustedNetworks> is empty");
  }

  @Test
  public void missingFileDisablesEverything() throws Exception {
    assertDisabledWithErrorContaining(configuredWithFile("private/networks.xml"),
        "the file of networks " + tempDir.resolve("private/networks.xml") + " does not exist");
  }

  @ParameterizedTest
  @ValueSource(strings = {
      // not well-formed
      "<trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>",
      // a DOCTYPE, which could load entities
      "<!DOCTYPE trustedNetworks [<!ENTITY range '10.20.0.0/16'>]>"
          + "<trustedNetworks><network cidr='&range;' role='metarDatasets'/></trustedNetworks>",
      "<!DOCTYPE trustedNetworks SYSTEM 'networks.dtd'><trustedNetworks/>"})
  public void unreadableFileDisablesEverything(String content) throws Exception {
    writeFile("networks.xml", content);
    assertDisabledWithErrorContaining(configuredWithFile("networks.xml"), "could not read the file of networks");
  }

  @ParameterizedTest
  @ValueSource(strings = {"<RestrictedAccess>" + NETWORKS + "</RestrictedAccess>",
      "<trustedNetworks xmlns='urn:x'><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"})
  public void fileWithTheWrongRootDisablesEverything(String content) throws Exception {
    writeFile("networks.xml", content);
    assertDisabledWithErrorContaining(configuredWithFile("networks.xml"), "the root element must be <trustedNetworks>");
  }

  @ParameterizedTest
  @ValueSource(strings = {
      // a file can't name another file
      "<trustedNetworks file='other.xml'><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>",
      "<trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/><netwrok/></trustedNetworks>",
      "<trustedNetworks>text<network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>"})
  public void structuralProblemInFileDisablesEverything(String content) throws Exception {
    Path file = writeFile("networks.xml", content);
    assertDisabledWithErrorContaining(configuredWithFile("networks.xml"),
        "TrustedNetworks: invalid configuration in " + file + ": ");
  }

  @Test
  public void invalidEntryInFileIsSkippedAndNamed() throws Exception {
    Path file = writeFile("networks.xml", "<trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/>"
        + "<network cidr='10.0.0.0/7' role='metarDatasets'/></trustedNetworks>");
    TrustedNetworks trustedNetworks = configuredWithFile("networks.xml");
    assertThat(trustedNetworks.isEnabled()).isTrue();
    List<String> errors = messages(startupEvents, Level.ERROR);
    assertThat(errors).hasSize(1);
    assertThat(errors.get(0)).startsWith("TrustedNetworks: skipping invalid entry in " + file
        + ": <network cidr=\"10.0.0.0/7\" role=\"metarDatasets\"/>: prefix /7");
  }

  @Test
  public void everyEntryInFileInvalidNamesTheFile() throws Exception {
    Path file = writeFile("networks.xml", "<trustedNetworks><network cidr='10.20.0.0/16'/></trustedNetworks>");
    TrustedNetworks trustedNetworks = configuredWithFile("networks.xml");
    assertDisabledWithErrorContaining(trustedNetworks, "TrustedNetworks DISABLED: every entry in " + file);
  }

  @Test
  public void emptyFileNamesTheFile() throws Exception {
    Path file = writeFile("networks.xml", "<trustedNetworks/>");
    TrustedNetworks trustedNetworks = configuredWithFile("networks.xml");
    assertThat(trustedNetworks.isEnabled()).isFalse();
    assertThat(messages(startupEvents, Level.WARN))
        .containsExactly("TrustedNetworks DISABLED: " + file + " is present but lists no networks");
  }

  @Test
  public void fileInThePublicDirectoryIsRefused() throws Exception {
    writeFile("public/networks.xml", NETWORKS);
    assertDisabledWithErrorContaining(configuredWithFile("public/networks.xml"),
        "which the TDS serves to anyone without a login");
    startupEvents.list.clear();
    assertDisabledWithErrorContaining(configuredWithFile("private/../public/networks.xml"),
        "which the TDS serves to anyone without a login");
  }

  @Test
  public void fileLinkedFromThePublicDirectoryIsRefused() throws Exception {
    Path file = writeFile("public/networks.xml", NETWORKS);
    Files.createDirectories(tempDir.resolve("private"));
    try {
      Files.createSymbolicLink(tempDir.resolve("private/networks.xml"), file);
    } catch (UnsupportedOperationException | IOException e) {
      Assumptions.abort("symbolic links are not supported here");
    }
    assertDisabledWithErrorContaining(configuredWithFile("private/networks.xml"),
        "which the TDS serves to anyone without a login");
  }

  @Test
  public void fileOthersCanWriteIsWarnedAbout() throws Exception {
    Path file = writeFile("networks.xml", NETWORKS);
    try {
      Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-rw-rw-"));
    } catch (UnsupportedOperationException e) {
      Assumptions.abort("not a POSIX file system");
    }
    TrustedNetworks trustedNetworks = configuredWithFile("networks.xml");
    assertThat(trustedNetworks.isEnabled()).isTrue();
    assertThat(messages(startupEvents, Level.WARN)).contains("TrustedNetworks: " + file
        + " can be written by its group and all users; anyone who can write it can trust a network. "
        + "Let only Tomcat's administrators write it");

    startupEvents.list.clear();
    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r-----"));
    configuredWithFile("networks.xml");
    assertThat(messages(startupEvents, Level.WARN)).isEmpty();
  }

  @Test
  public void reloadRereadsTheFileOfNetworks() throws Exception {
    writeFile("private/networks.xml", NETWORKS);
    TrustedNetworks trustedNetworks = configuredWithFile("private/networks.xml");
    Path config = tempDir.resolve("threddsConfig.xml");

    Path file = writeFile("private/networks.xml",
        "<trustedNetworks><network cidr='10.20.0.0/16' role='metarDatasets'/></trustedNetworks>");
    TrustedNetworks.ReloadResult result = trustedNetworks.reload(config.toFile(), tempDir.toFile(), BY);
    assertThat(result.enabled()).isTrue();
    assertThat(result.changes()).containsExactly("role=metarDatasets added=[] removed=[2001:db8:42::/48]");
    assertThat(result.messages()).contains("INFO TrustedNetworks: networks read from " + file);

    Files.delete(file);
    result = trustedNetworks.reload(config.toFile(), tempDir.toFile(), BY);
    assertThat(result.enabled()).isFalse();
    assertThat(result.changes()).containsExactly("role=metarDatasets added=[] removed=[10.20.0.0/16]");
    assertThat(permits(trustedNetworks, from("10.20.3.4"), "metarDatasets")).isFalse();
  }
}
