/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet.restrict;

import com.google.common.net.InetAddresses;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jdom2.Attribute;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import thredds.util.ThreddsConfigReader;
import ucar.nc2.internal.xml.SafeXml;

/**
 * Networks whose requests for a restricted dataset skip authentication.
 * <p>
 * A dataset declared with {@code restrictAccess="role"} normally requires an authenticated user with that role. An
 * administrator may list networks in CIDR notation in {@code threddsConfig.xml}, each trusted for one or more roles:
 *
 * <pre>
 * &lt;RestrictedAccess&gt;
 *   &lt;trustedNetworks&gt;
 *     &lt;network cidr="2001:db8:42::/48" role="metarDatasets"/&gt;
 *     &lt;network cidr="10.20.0.0/16"&gt;
 *       &lt;role&gt;metarDatasets&lt;/role&gt;
 *       &lt;role&gt;fieldProject&lt;/role&gt;
 *     &lt;/network&gt;
 *   &lt;/trustedNetworks&gt;
 * &lt;/RestrictedAccess&gt;
 * </pre>
 * <p>
 * A request whose remote address ({@link HttpServletRequest#getRemoteAddr()}) is in one of the networks listed for
 * every role that applies to the dataset is then let through without authentication. Behind a reverse proxy the remote
 * address is the proxy's unless Tomcat's {@code RemoteIpValve} is configured; forwarding headers are never read here.
 *
 * @see <a href=
 * "https://docs.unidata.ucar.edu/tds/current/adminguide/restrict_access_to_tds.html#allow-trusted-networks-to-access-restricted-datasets">
 * Allow Trusted Networks To Access Restricted Datasets</a>
 */
@Component
public class TrustedNetworks {

  // Name of the configuration element, a child of the root of threddsConfig.xml, and
  // children element/attribute names.
  public static final String CONFIG_ELEMENT = "RestrictedAccess";
  static final String TRUSTED_NETWORKS_ELEMENT = "trustedNetworks";
  static final String NETWORK_ELEMENT = "network";
  static final String CIDR_ATTRIBUTE = "cidr";
  static final String ROLE_ATTRIBUTE = "role";
  static final String ROLE_ELEMENT = "role";
  static final String FILE_ATTRIBUTE = "file";

  // Directory, under the content directory, that the TDS serves to anyone
  private static final String PUBLIC_DIRECTORY = "public";
  private static final String CONFIG_PATH = CONFIG_ELEMENT + "." + TRUSTED_NETWORKS_ELEMENT;

  // Request attribute set to the roles (comma separated) on a request let through, for the access log.
  public static final String BYPASS_REQUEST_ATTRIBUTE = "tds.restrict.bypass";
  static final String BYPASS_LOGGER_NAME = "thredds.restrict.bypass";

  // Marks a request whose browser refusal has been logged; not for the access log
  private static final String BROWSER_LOGGED_ATTRIBUTE = TrustedNetworks.class.getName() + ".browserRefusalLogged";

  static final int MIN_IPV4_PREFIX = 8;
  static final int MIN_IPV6_PREFIX = 48;

  static final String DOCS_URL =
      "https://docs.unidata.ucar.edu/tds/current/adminguide/restrict_access_to_tds.html#allow-trusted-networks-to-access-restricted-datasets";

  private static final Logger log = LoggerFactory.getLogger(TrustedNetworks.class);
  private static final Logger startupLog = LoggerFactory.getLogger("serverStartup");
  private static final Logger bypassLog = LoggerFactory.getLogger(BYPASS_LOGGER_NAME);

  // Ranges often shared by many unrelated hosts or users (allowed, but warned)
  private static final Map<CidrRange, String> SHARED_RANGES = new LinkedHashMap<>();

  static {
    SHARED_RANGES.put(CidrRange.parse("127.0.0.0/8"),
        "loopback; a reverse proxy on this host would make every request appear to come from here");
    SHARED_RANGES.put(CidrRange.parse("::1/128"),
        "loopback; a reverse proxy on this host would make every request appear to come from here");
    SHARED_RANGES.put(CidrRange.parse("100.64.0.0/10"), "carrier-grade NAT, shared by many unrelated users");
    SHARED_RANGES.put(CidrRange.parse("169.254.0.0/16"), "link-local");
    SHARED_RANGES.put(CidrRange.parse("fe80::/10"), "link-local");
  }

  // Immutable. Replaced as a whole, so a request sees either the old configuration or the new one, never a mix
  private volatile Networks networks = Networks.EMPTY;

  /**
   * Read the configuration at startup, replacing any earlier one. Messages go to the {@code serverStartup} log.
   *
   * @param restrictedAccess every child of the root of threddsConfig.xml named {@value #CONFIG_ELEMENT}, ignoring case,
   *                         in document order; empty or null if there is none
   * @param contentDir       the TDS content directory ({@code ${tds.content.root.path}/thredds}), against which a
   *                         relative {@value #FILE_ATTRIBUTE} path is resolved; if null, only an absolute path is
   *                         accepted
   * @return true if the feature is enabled
   */
  public synchronized boolean configure(@Nullable List<Element> restrictedAccess, @Nullable File contentDir) {
    Parsed parsed = parse(restrictedAccess, contentDir);
    networks = Networks.of(parsed.rangesByRole);
      for (Message message : parsed.messages) {
          message.logTo(startupLog);
      }
    return !parsed.rangesByRole.isEmpty();
  }

  /**
   * {@link #configure(List, File)} without a content directory.
   */
  boolean configure(@Nullable List<Element> restrictedAccess) {
    return configure(restrictedAccess, null);
  }

  /**
   * Read the configuration again from threddsConfig.xml while the server runs, replacing the current one. The rules are
   * those of {@link #configure}: an invalid entry is skipped, and a problem with the structure disables the feature. A
   * file that is missing or is not well-formed XML disables it too. Messages go to this class's log, and what changed
   * goes to the {@value #BYPASS_LOGGER_NAME} log. Only {@value #CONFIG_ELEMENT} is read; no other setting in the file
   * is applied. A file of networks that it names is read again too.
   *
   * @param configFile  threddsConfig.xml
   * @param contentDir  the TDS content directory, as for {@link #configure(List, File)}
   * @param requestedBy who asked for the reload, for the logs
   * @return what was read and what changed
   */
  public synchronized ReloadResult reload(File configFile, @Nullable File contentDir, String requestedBy) {
    Parsed parsed;
    if (!configFile.isFile()) {
      parsed = Parsed.disabled(Message.error("TrustedNetworks DISABLED: " + configFile.getPath()
          + " does not exist; normal authentication applies to all restricted datasets"));
    } else {
      try {
        Element root = ThreddsConfigReader.readRootElement(configFile);
        parsed = parse(ThreddsConfigReader.getRootChildrenIgnoreCase(root, CONFIG_ELEMENT), contentDir);
          if (parsed.messages.isEmpty()) {
              parsed = Parsed.disabled(Message.info("TrustedNetworks DISABLED: " + CONFIG_PATH + " is not configured"));
          }
      } catch (IOException | JDOMException e) {
        parsed = Parsed.disabled(Message.error("TrustedNetworks DISABLED: could not read " + configFile.getPath() + ": "
            + e.getMessage() + "; normal authentication applies to all restricted datasets"));
      }
    }

    Map<String, List<CidrRange>> before = networks.rangesByRole;
    networks = Networks.of(parsed.rangesByRole);
    boolean enabled = !parsed.rangesByRole.isEmpty();

    log.info("TrustedNetworks: reloading {} ({})", configFile.getPath(), requestedBy);
      for (Message message : parsed.messages) {
          message.logTo(log);
      }

    List<String> changes = describeChanges(before, parsed.rangesByRole);
    bypassLog.info("configuration reloaded ({}): {}", requestedBy, enabled ? "ENABLED" : "DISABLED");
      for (String change : changes) {
          bypassLog.info("configuration change: {}", change);
      }

    return ReloadResult.of(enabled, parsed.messages, changes);
  }

  // For each role whose ranges changed: the ranges added and removed. "none" if nothing changed.
  private static List<String> describeChanges(Map<String, List<CidrRange>> before, Map<String, List<CidrRange>> after) {
    Set<String> roles = new LinkedHashSet<>(before.keySet());
    roles.addAll(after.keySet());
    List<String> changes = new ArrayList<>();
    for (String role : roles) {
      List<CidrRange> old = before.getOrDefault(role, Collections.emptyList());
      List<CidrRange> now = after.getOrDefault(role, Collections.emptyList());
      // sets, so that comparing long lists is not quadratic
      Set<CidrRange> oldSet = new HashSet<>(old);
      Set<CidrRange> nowSet = new HashSet<>(now);
      List<CidrRange> added = now.stream().filter(r -> !oldSet.contains(r)).toList();
      List<CidrRange> removed = old.stream().filter(r -> !nowSet.contains(r)).toList();
        if (!added.isEmpty() || !removed.isEmpty()) {
            changes.add("role=" + role + " added=" + added + " removed=" + removed);
        }
    }
      if (changes.isEmpty()) {
          changes.add("none");
      }
    return changes;
  }

  // Read a configuration, changing nothing. Problems with the structure disable the whole feature; problems with one
  // entry skip that entry.
  private static Parsed parse(@Nullable List<Element> restrictedAccess, @Nullable File contentDir) {
      if (restrictedAccess == null || restrictedAccess.isEmpty()) {
          return Parsed.disabled();
      }

    List<String> errors = new ArrayList<>();
    List<String> skipped = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    Map<String, Set<CidrRange>> result = new LinkedHashMap<>();
    List<Message> messages = new ArrayList<>();

    // Each error and skipped entry starts with where it is (e.g. "in <source>: ")
    String in = "in " + CONFIG_PATH + ": ";
      if (restrictedAccess.size() > 1) {
          errors.add(
              in + "<" + CONFIG_ELEMENT + "> appears " + restrictedAccess.size() + " times; only one is allowed");
      }

    List<Element> trustedNetworksElements = new ArrayList<>();
    for (Element elem : restrictedAccess) {
        if (!elem.getName().equals(CONFIG_ELEMENT)) {
            errors
                .add(in + "found <" + elem.getName() + ">; element names are case-sensitive, use <" + CONFIG_ELEMENT
                    + ">");
        }
        for (Attribute attribute : elem.getAttributes()) {
            errors.add(in + "unexpected attribute '" + attribute.getQualifiedName() + "' on <" + elem.getName() + ">");
        }
      for (Element child : elem.getChildren()) {
        if (child.getName().equals(TRUSTED_NETWORKS_ELEMENT) && child.getNamespace() == elem.getNamespace()) {
          trustedNetworksElements.add(child);
        } else if (child.getName().equalsIgnoreCase(TRUSTED_NETWORKS_ELEMENT)) {
          errors.add(in + "found <" + child.getName() + "> in <" + elem.getName()
              + ">; element names are case-sensitive, use <" + TRUSTED_NETWORKS_ELEMENT + ">");
        } else {
          errors.add(in + "unexpected element <" + child.getName() + "> in <" + elem.getName() + ">; only <"
              + TRUSTED_NETWORKS_ELEMENT + "> is allowed");
        }
      }
        if (!elem.getTextTrim().isEmpty()) {
            errors.add(in + "unexpected text '" + elem.getTextTrim() + "' in <" + elem.getName() + ">");
        }
    }
      if (trustedNetworksElements.size() > 1) {
          errors.add(in + "<" + TRUSTED_NETWORKS_ELEMENT + "> appears " + trustedNetworksElements.size()
              + " times; only one is allowed");
      }

    // Where the entries are located (directly in threddsConfig.xml, or a file of their own)
    String source = CONFIG_PATH;
      for (Element trustedNetworks : trustedNetworksElements) {
          source = readTrustedNetworks(trustedNetworks, contentDir, errors, skipped, warnings, result);
      }

    if (!errors.isEmpty()) {
        for (String error : errors) {
            messages.add(Message.error("TrustedNetworks: invalid configuration " + error));
        }
        for (String entry : skipped) {
            messages.add(Message.error("TrustedNetworks: invalid entry " + entry));
        }
      messages.add(Message.error("TrustedNetworks DISABLED: " + errors.size() + " problem"
          + (errors.size() == 1 ? "" : "s") + " with the structure of " + CONFIG_PATH
          + "; normal authentication applies to all restricted datasets. See " + DOCS_URL));
      return new Parsed(Collections.emptyMap(), messages);
    }

      for (String entry : skipped) {
          messages.add(Message.error("TrustedNetworks: skipping invalid entry " + entry));
      }

    if (result.isEmpty()) {
        if (skipped.isEmpty()) {
            messages.add(Message.warn("TrustedNetworks DISABLED: " + source + " is present but lists no networks"));
        } else {
            messages.add(Message.error("TrustedNetworks DISABLED: every entry in " + source
                + " is invalid; normal authentication applies to all restricted datasets. See " + DOCS_URL));
        }
      return new Parsed(Collections.emptyMap(), messages);
    }

    Map<String, List<CidrRange>> frozen = new LinkedHashMap<>();
    result.forEach((role, ranges) -> frozen.put(role, List.copyOf(ranges)));

      if (!source.equals(CONFIG_PATH)) {
          messages.add(Message.info("TrustedNetworks: networks read from " + source));
      }
      for (Map.Entry<String, List<CidrRange>> entry : frozen.entrySet()) {
          messages.add(Message.info("TrustedNetworks ENABLED: role=" + entry.getKey() + " ranges=" + entry.getValue()));
      }
      if (!skipped.isEmpty()) {
          messages.add(Message.warn("TrustedNetworks ENABLED with " + skipped.size() + " invalid entr"
              + (skipped.size() == 1 ? "y" : "ies") + " skipped; see the errors above. See " + DOCS_URL));
      }
      for (String warning : warnings) {
          messages.add(Message.warn("TrustedNetworks: " + warning));
      }
    messages.add(Message.info(
        "TrustedNetworks: requests from these networks skip authentication for datasets with the matching restrictAccess role. "
            + "Requests from web browsers are not let through. Behind a reverse proxy, configure Tomcat's RemoteIpValve first. See "
            + DOCS_URL));
    return new Parsed(Collections.unmodifiableMap(frozen), messages);
  }

  /**
   * Read a {@code trustedNetworks} element of threddsConfig.xml: its {@code network} entries, or the file of networks
   * that its {@value #FILE_ATTRIBUTE} attribute names.
   *
   * @param errors   problems with the structure, which disable the whole feature, are added here
   * @param skipped  each invalid entry, with what is wrong with it, is added here; the entry is left out
   * @param warnings ranges often shared by many users, and a file others can write, are added here
   * @param result   the valid ranges, by role
   * @return where the entries are: RestrictedAccess.trustedNetworks, or the path of the file
   */
  private static String readTrustedNetworks(Element trustedNetworks, @Nullable File contentDir, List<String> errors,
      List<String> skipped, List<String> warnings, Map<String, Set<CidrRange>> result) {
    String in = "in " + CONFIG_PATH + ": ";
    String fileRef = null;
    for (Attribute attribute : trustedNetworks.getAttributes()) {
        if (attribute.getName().equals(FILE_ATTRIBUTE) && attribute.getNamespace() == Namespace.NO_NAMESPACE) {
            fileRef = attribute.getValue();
        } else {
            errors.add(
                in + "unexpected attribute '" + attribute.getQualifiedName() + "' on <" + TRUSTED_NETWORKS_ELEMENT
                    + ">");
        }
    }
    if (fileRef == null) {
      readNetworks(trustedNetworks, CONFIG_PATH, errors, skipped, warnings, result);
      return CONFIG_PATH;
    }

    // The entries are in a file of their own or in threddsConfig.xml directly, but never both.
    if (!trustedNetworks.getChildren().isEmpty() || !trustedNetworks.getTextTrim().isEmpty()) {
      errors.add(in + "<" + TRUSTED_NETWORKS_ELEMENT + "> has a '" + FILE_ATTRIBUTE
          + "' attribute and content; list the networks either in the file or here, not both");
      return CONFIG_PATH;
    }
    File file = resolveNetworksFile(fileRef, contentDir, errors);
      if (file == null) {
          return CONFIG_PATH;
      }
    Element root = readNetworksFile(file, contentDir, errors, warnings);
      if (root == null) {
          return file.getPath();
      }

    String inFile = "in " + file.getPath() + ": ";
    if (!root.getName().equals(TRUSTED_NETWORKS_ELEMENT) || root.getNamespace() != Namespace.NO_NAMESPACE) {
      errors.add(inFile + "the root element must be <" + TRUSTED_NETWORKS_ELEMENT + ">, not <" + root.getQualifiedName()
          + ">");
      return file.getPath();
    }
    // A file can't try to name another file
      for (Attribute attribute : root.getAttributes()) {
          errors.add(
              inFile + "unexpected attribute '" + attribute.getQualifiedName() + "' on <" + TRUSTED_NETWORKS_ELEMENT
                  + ">");
      }
    readNetworks(root, file.getPath(), errors, skipped, warnings, result);
    return file.getPath();
  }

  @Nullable
  private static File resolveNetworksFile(String fileRef, @Nullable File contentDir, List<String> errors) {
    String in = "in " + CONFIG_PATH + ": ";
    if (fileRef.isBlank()) {
      errors.add(in + "the '" + FILE_ATTRIBUTE + "' attribute on <" + TRUSTED_NETWORKS_ELEMENT + "> is empty");
      return null;
    }
    Path path;
    try {
      path = Paths.get(fileRef);
    } catch (InvalidPathException e) {
      errors
          .add(in + "the '" + FILE_ATTRIBUTE + "' attribute '" + fileRef + "' is not a valid path: " + e.getMessage());
      return null;
    }
    if (!path.isAbsolute()) {
      if (contentDir == null) {
        errors.add(in + "the '" + FILE_ATTRIBUTE + "' attribute '" + fileRef
            + "' is a relative path, but the content directory is not known; use an absolute path");
        return null;
      }
      path = contentDir.toPath().resolve(path);
    }
    return path.normalize().toFile();
  }

  // Parse a file of networks, or return null, with an error added, if it can't be used. It must not be in the public
  // content directory. A warning is added if group or others can write it.
  @Nullable
  private static Element readNetworksFile(File file, @Nullable File contentDir, List<String> errors,
      List<String> warnings) {
    String in = "in " + CONFIG_PATH + ": ";
    if (!file.isFile()) {
      errors.add(in + "the file of networks " + file.getPath() + " does not exist or is not a regular file");
      return null;
    }
    try {
      if (contentDir != null) {
        Path publicDir = new File(contentDir, PUBLIC_DIRECTORY).getCanonicalFile().toPath();
        if (file.getCanonicalFile().toPath().startsWith(publicDir)) {
          errors.add(in + "the file of networks " + file.getPath() + " is in " + publicDir
              + ", which the TDS serves to anyone without a login; move it");
          return null;
        }
      }

      SAXBuilder builder = SafeXml.newSAXBuilder();
      Element root = builder.build(file).getRootElement();

      try {
        Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file.toPath());
        List<String> writers = new ArrayList<>();
          if (permissions.contains(PosixFilePermission.GROUP_WRITE)) {
              writers.add("its group");
          }
          if (permissions.contains(PosixFilePermission.OTHERS_WRITE)) {
              writers.add("all users");
          }
          if (!writers.isEmpty()) {
              warnings.add(file.getPath() + " can be written by " + String.join(" and ", writers)
                  + "; anyone who can write it can trust a network. Let only Tomcat's administrators write it");
          }
      } catch (UnsupportedOperationException | IOException e) {
        // not a POSIX file system: nothing to check
      }
      return root;
    } catch (IOException | JDOMException e) {
      errors.add(in + "could not read the file of networks " + file.getPath() + ": " + e.getMessage());
      return null;
    }
  }

  // Read the network entries of a trustedNetworks element
  private static void readNetworks(Element trustedNetworks, String source, List<String> errors, List<String> skipped,
      List<String> warnings, Map<String, Set<CidrRange>> result) {
    String in = "in " + source + ": ";
      if (!trustedNetworks.getTextTrim().isEmpty()) {
          errors.add(
              in + "unexpected text '" + trustedNetworks.getTextTrim() + "' in <" + TRUSTED_NETWORKS_ELEMENT + ">");
      }

    for (Element child : trustedNetworks.getChildren()) {
      if (!child.getName().equals(NETWORK_ELEMENT) || child.getNamespace() != trustedNetworks.getNamespace()) {
        // Might be a setting this version does not know which could be intended to narrow every entry (safest thing
        // to do is bail)
        errors.add(in + "unexpected element " + describe(child) + " in <" + TRUSTED_NETWORKS_ELEMENT + ">; only <"
            + NETWORK_ELEMENT + "> is allowed");
        continue;
      }
      readNetwork(child, in, skipped, warnings, result);
    }
  }

  // Read one network entry. An invalid entry is skipped whole.
  private static void readNetwork(Element network, String in, List<String> skipped, List<String> warnings,
      Map<String, Set<CidrRange>> result) {
    List<String> problems = new ArrayList<>();

    String cidr = null;
    String roleAttribute = null;
    for (Attribute attribute : network.getAttributes()) {
      boolean ours = attribute.getNamespace() == network.getNamespace();
        if (ours && attribute.getName().equals(CIDR_ATTRIBUTE)) {
            cidr = attribute.getValue();
        } else if (ours && attribute.getName().equals(ROLE_ATTRIBUTE)) {
            roleAttribute = attribute.getValue();
        } else {
            problems.add("unexpected attribute '" + attribute.getQualifiedName() + "'");
        }
    }

    // The roles, in the order listed
    List<String> roleElements = new ArrayList<>();
    for (Element child : network.getChildren()) {
      if (!child.getName().equals(ROLE_ELEMENT) || child.getNamespace() != network.getNamespace()) {
        problems.add("unexpected element <" + child.getQualifiedName() + ">; only <" + ROLE_ELEMENT + "> is allowed");
        continue;
      }
        if (!child.getAttributes().isEmpty()) {
            problems.add("<" + ROLE_ELEMENT + "> must not have attributes");
        }
        if (!child.getChildren().isEmpty()) {
            problems.add("<" + ROLE_ELEMENT + "> must not contain elements");
        }
      String role = child.getTextTrim();
        if (role.isEmpty()) {
            problems.add("a <" + ROLE_ELEMENT + "> element is empty");
        }
      roleElements.add(role);
    }

    if (roleAttribute != null && !roleElements.isEmpty()) {
      problems.add(
          "give the role as the '" + ROLE_ATTRIBUTE + "' attribute or as <" + ROLE_ELEMENT + "> elements, not both");
    } else if (roleAttribute == null && roleElements.isEmpty()) {
      problems.add(
          "a role is required: a '" + ROLE_ATTRIBUTE + "' attribute, or one or more <" + ROLE_ELEMENT + "> elements");
    } else if (roleAttribute != null) {
        if (roleAttribute.isBlank()) {
            problems.add("the '" + ROLE_ATTRIBUTE + "' attribute is empty");
        } else if (!roleAttribute.equals(roleAttribute.trim())) {
            problems.add("role '" + roleAttribute + "' has leading or trailing spaces");
        }
    }

    String text = network.getTextTrim();
    CidrRange range = null;
    if (cidr == null) {
      if (!text.isEmpty()) {
        // The range in the text was the layout before the cidr attribute
        String role = roleAttribute != null ? roleAttribute : "...";
        problems.add("the range goes in the '" + CIDR_ATTRIBUTE + "' attribute, not in the text: write <"
            + NETWORK_ELEMENT + " " + CIDR_ATTRIBUTE + "=\"" + text + "\" " + ROLE_ATTRIBUTE + "=\"" + role + "\"/>");
      } else {
        problems.add("the '" + CIDR_ATTRIBUTE + "' attribute is required");
      }
    } else {
        if (!text.isEmpty()) {
            problems.add("must not contain text");
        }
      if (!cidr.equals(cidr.trim())) {
        problems.add("range '" + cidr + "' has leading or trailing spaces");
      } else {
        try {
          range = CidrRange.parse(cidr);
          int minPrefix = range.isIpv4() ? MIN_IPV4_PREFIX : MIN_IPV6_PREFIX;
            if (range.getPrefixLength() < minPrefix) {
                problems.add("prefix /" + range.getPrefixLength() + " is broader than the allowed minimum /" + minPrefix
                    + "; list narrower ranges instead");
            }
        } catch (IllegalArgumentException e) {
          problems.add(e.getMessage());
        }
      }
    }

    // The whole entry is left out, never just the part that is wrong
    if (!problems.isEmpty()) {
      skipped.add(in + describe(network) + ": " + String.join("; ", problems));
      return;
    }

    Set<String> roles = new LinkedHashSet<>();
    if (roleAttribute != null) {
      roles.add(roleAttribute);
      // A role name may contain a comma (an LDAP distinguished name), so the attribute is never split
        if (roleAttribute.indexOf(',') >= 0) {
            warnings.add(
                in + describe(network) + ": '" + roleAttribute + "' is read as one role; to trust this range for"
                    + " several roles, list each in a <" + ROLE_ELEMENT + "> element");
        }
    }
    for (String role : roleElements) {
        if (!roles.add(role)) {
            warnings.add(in + describe(network) + ": role '" + role + "' is listed more than once");
        }
    }

    for (Map.Entry<CidrRange, String> shared : SHARED_RANGES.entrySet()) {
        if (range.overlaps(shared.getKey())) {
            warnings.add("role=" + String.join(",", roles) + " range " + range + " overlaps " + shared.getKey() + " ("
                + shared.getValue() + ")");
        }
    }

    // A set keeps the listed order and drops duplicates without scanning the entries so far
      for (String role : roles) {
          result.computeIfAbsent(role, r -> new LinkedHashSet<>()).add(range);
      }
  }

  // An element as it appears in the configuration (its attributes, text and elements.)
  // Used to assist in logging messages.
  private static String describe(Element elem) {
    StringBuilder sb = new StringBuilder();
    describe(elem, sb);
    return sb.toString();
  }

  // (More) human friendly description for logging
  // Much closer to what is contained in the config file.
  private static void describe(Element elem, StringBuilder sb) {
    sb.append('<').append(elem.getQualifiedName());
      for (Attribute attribute : elem.getAttributes()) {
          sb.append(' ').append(attribute.getQualifiedName()).append("=\"").append(attribute.getValue()).append('"');
      }
    String text = elem.getTextTrim();
    if (text.isEmpty() && elem.getChildren().isEmpty()) {
      sb.append("/>");
      return;
    }
    sb.append('>').append(text);
      for (Element child : elem.getChildren()) {
          describe(child, sb);
      }
    sb.append("</").append(elem.getQualifiedName()).append('>');
  }


  /**
   * Is the Trusted Networks feature enabled?
   */
  public boolean isEnabled() {
    return !networks.rangesByRole.isEmpty();
  }

  /**
   * The configured ranges, by role. Empty when disabled.
   */
  public Map<String, List<CidrRange>> getRangesByRole() {
    return networks.rangesByRole;
  }

  /**
   * Check if the request can skip authentication for a dataset restricted to all of the supplied roles.
   *
   * @param req   the request
   * @param roles every restrictAccess role that applies to the dataset
   * @return the decision; {@link Decision#isPermitted()} only if the remote address is in a network trusted for every
   * role, and the request is not from a browser
   */
  public Decision check(HttpServletRequest req, Collection<String> roles) {
    Map<String, CidrMatcher> current = networks.matcherByRole;
      if (current.isEmpty() || roles == null || roles.isEmpty()) {
          return Decision.NOT_TRUSTED;
      }

    byte[] address = null;
    Map<String, CidrRange> matched = new LinkedHashMap<>();
    for (String role : roles) {
      CidrMatcher matcher = role == null ? null : current.get(role);
        if (matcher == null) {
            return Decision.NOT_TRUSTED;
        }
      if (address == null) {
        InetAddress parsed = parseRemoteAddress(req.getRemoteAddr());
          if (parsed == null) {
              return Decision.NOT_TRUSTED;
          }
        address = parsed.getAddress();
      }
      // The first listed range that contains the address, found without scanning the list
      CidrRange match = matcher.find(address);
        if (match == null) {
            return Decision.NOT_TRUSTED;
        }
      matched.put(role, match);
    }

    String browserHeader = findBrowserHeader(req);
      if (browserHeader != null) {
          return new Decision(Decision.Outcome.BROWSER, matched, browserHeader);
      }
    return new Decision(Decision.Outcome.PERMITTED, matched, null);
  }

  /**
   * Act on a decision from {@link #check}, once nothing else is left to check.
   * <br>
   * Each request is logged once, however often it is recorded.
   *
   * @param req      the request
   * @param res      the response; may be null
   * @param decision the result of {@link #check} for this request
   */
  public void record(HttpServletRequest req, @Nullable HttpServletResponse res, Decision decision) {
    String roles = String.join(",", decision.rangeByRole.keySet());
    switch (decision.outcome) {
      case PERMITTED: {
        // some services check the same request more than once; log it once
        boolean alreadyLogged = roles.equals(req.getAttribute(BYPASS_REQUEST_ATTRIBUTE));
        req.setAttribute(BYPASS_REQUEST_ATTRIBUTE, roles);
          if (res != null) {
              res.setHeader("Cache-Control", "private");
          }
        if (!alreadyLogged) {
          String ranges =
              decision.rangeByRole.values().stream().map(CidrRange::toString).collect(Collectors.joining(","));
          bypassLog.info("remote={} role={} range={} path={}", req.getRemoteAddr(), roles, ranges, pathOf(req));
        }
        break;
      }
      case BROWSER: {
        if (req.getAttribute(BROWSER_LOGGED_ATTRIBUTE) == null) {
          req.setAttribute(BROWSER_LOGGED_ATTRIBUTE, Boolean.TRUE);
          log.info(
              "TrustedNetworks: not skipping authentication for a web browser request (it sent the {} header): remote={} role={} path={}",
              decision.browserHeader, req.getRemoteAddr(), roles, pathOf(req));
        }
        break;
      }
      default:
        break;
    }
  }

  private static String pathOf(HttpServletRequest req) {
    String query = req.getQueryString();
    return query == null ? req.getRequestURI() : req.getRequestURI() + "?" + query;
  }

  // The name of the first header that shows this request comes from a web browser, or null if there is none.
  @Nullable
  static String findBrowserHeader(HttpServletRequest req) {
    Enumeration<String> names = req.getHeaderNames();
      if (names == null) {
          return null;
      }
    while (names.hasMoreElements()) {
      String name = names.nextElement();
        if (name == null) {
            continue;
        }
      String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("sec-fetch-") || lower.equals("origin")) {
            return name;
        }
    }
    return null;
  }

  // Parse an IP literal without any DNS lookup; null if it is not one. A zone id is dropped.
  @Nullable
  static InetAddress parseRemoteAddress(@Nullable String remoteAddr) {
      if (remoteAddr == null || remoteAddr.isEmpty()) {
          return null;
      }
    String literal = remoteAddr;
      if (literal.startsWith("[") && literal.endsWith("]")) {
          literal = literal.substring(1, literal.length() - 1);
      }
    int zone = literal.indexOf('%');
      if (zone >= 0) {
          literal = literal.substring(0, zone);
      }
      if (!InetAddresses.isInetAddress(literal)) {
          return null;
      }
    return InetAddresses.forString(literal);
  }

  /**
   * A message about the configuration, to be logged.
   */
  private record Message(Level level, String text) {

    private enum Level {
      INFO, WARN, ERROR
    }

    static Message info(String text) {
      return new Message(Level.INFO, text);
    }

    static Message warn(String text) {
      return new Message(Level.WARN, text);
    }

    static Message error(String text) {
      return new Message(Level.ERROR, text);
    }

    void logTo(Logger logger) {
      switch (level) {
        case ERROR:
          logger.error(text);
          break;
        case WARN:
          logger.warn(text);
          break;
        default:
          logger.info(text);
      }
    }

    @Override
    @Nonnull
    public String toString() {
      return level + " " + text;
    }
  }

  /**
   * The ranges in use, by role, and a matcher for each role's ranges.
   */
  private record Networks(Map<String, List<CidrRange>> rangesByRole, Map<String, CidrMatcher> matcherByRole) {

    static final Networks EMPTY = new Networks(Collections.emptyMap(), Collections.emptyMap());

    static Networks of(Map<String, List<CidrRange>> rangesByRole) {
        if (rangesByRole.isEmpty()) {
            return EMPTY;
        }
      Map<String, CidrMatcher> matchers = new HashMap<>();
      rangesByRole.forEach((role, ranges) -> matchers.put(role, new CidrMatcher(ranges)));
      return new Networks(rangesByRole, Collections.unmodifiableMap(matchers));
    }
  }

  // What reading a configuration found: the ranges to use, empty if the feature is disabled, and what to log.
  private record Parsed(Map<String, List<CidrRange>> rangesByRole, List<Message> messages) {

    private Parsed(Map<String, List<CidrRange>> rangesByRole, List<Message> messages) {
      this.rangesByRole = rangesByRole;
      this.messages = List.copyOf(messages);
    }

    static Parsed disabled(Message... messages) {
      return new Parsed(Collections.emptyMap(), Arrays.asList(messages));
    }
  }

  /**
   * The result of {@link #reload}.
   */
  public record ReloadResult(boolean enabled, List<String> messages, List<String> changes) {

    public ReloadResult {
      messages = List.copyOf(messages);
      changes = List.copyOf(changes);
    }

    private static ReloadResult of(boolean enabled, List<Message> messages, List<String> changes) {
      return new ReloadResult(enabled, messages.stream().map(Message::toString).toList(), changes);
    }

    /**
     * Is the Trusted Network feature enabled after reload?
     */
    @Override
    public boolean enabled() {
      return enabled;
    }

    /**
     * What reading the configuration found, as logged, each starting with its level (INFO, WARN or ERROR).
     */
    @Override
    public List<String> messages() {
      return messages;
    }

    /**
     * For each role whose ranges changed, the ranges added and removed; just "none" if nothing changed.
     */
    @Override
    public List<String> changes() {
      return changes;
    }

    /**
     * A plain-text report, for the administrator who asked for the reload.
     */
    public String toText() {
      StringBuilder sb = new StringBuilder();
      sb.append("TrustedNetworks ").append(enabled ? "ENABLED" : "DISABLED").append('\n');
        for (String message : messages) {
            sb.append(message).append('\n');
        }
      sb.append("Changes:\n");
        for (String change : changes) {
            sb.append("  ").append(change).append('\n');
        }
      return sb.toString();
    }

    @Override
    @Nonnull
    public String toString() {
      return toText();
    }
  }

  /**
   * The result of {@link #check}: whether a request may skip authentication, and why.
   */
  public static final class Decision {

    enum Outcome {
      /**
       * the feature is off, or the address is not trusted for every role
       */
      NOT_TRUSTED,
      /**
       * the address is trusted for every role, but the request is from a web browser
       */
      BROWSER,
      /**
       * let through
       */
      PERMITTED
    }

    static final Decision NOT_TRUSTED = new Decision(Outcome.NOT_TRUSTED, Collections.emptyMap(), null);

    private final Outcome outcome;
    private final Map<String, CidrRange> rangeByRole;
    private final String browserHeader;

    private Decision(Outcome outcome, Map<String, CidrRange> rangeByRole, @Nullable String browserHeader) {
      this.outcome = outcome;
      this.rangeByRole = Collections.unmodifiableMap(new LinkedHashMap<>(rangeByRole));
      this.browserHeader = browserHeader;
    }

    /**
     * May the request skip authentication?
     */
    public boolean isPermitted() {
      return outcome == Outcome.PERMITTED;
    }

    /**
     * Is the address trusted for every role, but the request refused because it is from a web browser?
     */
    public boolean isBrowserRefusal() {
      return outcome == Outcome.BROWSER;
    }

    /**
     * The range that matched, by role; empty unless the address is trusted for every role.
     */
    public Map<String, CidrRange> getRangeByRole() {
      return rangeByRole;
    }

    @Override
    public String toString() {
      return outcome + (rangeByRole.isEmpty() ? "" : " " + rangeByRole);
    }
  }
}
