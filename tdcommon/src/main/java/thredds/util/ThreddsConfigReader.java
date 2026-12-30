/*
 * Copyright (c) 1998-2018 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.util;

import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;
import org.springframework.util.StringUtils;
import ucar.nc2.internal.xml.SafeXml;
import ucar.nc2.units.TimeDuration;
import ucar.nc2.util.xml.RuntimeConfigParser;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.StringTokenizer;
import javax.annotation.Nullable;

/**
 * read threddsConfig.xml, make elements available
 * used by Tds and Tdm
 *
 * @author caron
 * @since 5/15/13
 */
public class ThreddsConfigReader {
  private org.slf4j.Logger log;
  private Element rootElem;

  public ThreddsConfigReader(String filename, org.slf4j.Logger log) {
    this.log = log;

    File file = new File(filename);
    if (!file.exists())
      return;
    log.info("ThreddsConfigReader reading xml file = " + filename);

    try {
      rootElem = readRootElement(file);
    } catch (IOException | JDOMException e) {
      log.error("ThreddsConfigReader: incorrectly formed xml file [" + filename + "]: " + e.getMessage());
      return;
    }

    // nj22 runtime loading
    Element elem = rootElem.getChild("nj22Config");
    if (elem != null) {
      StringBuilder errlog = new StringBuilder();
      RuntimeConfigParser.read(elem, errlog);
      if (errlog.length() > 0)
        // System.out.println( "ThreddsConfig:WARN: " + errlog.toString());
        log.warn("ThreddsConfigReader nj22Config: {}", errlog.toString());
    }
  }

  /**
   * Parse a configuration file as the constructor does, but do not apply its settings.
   *
   * @param file the configuration file
   * @return its root element
   * @throws IOException if the file cannot be read
   * @throws JDOMException if it is not well-formed XML
   */
  public static Element readRootElement(File file) throws IOException, JDOMException {
    try (InputStream is = new FileInputStream(file)) {
      SAXBuilder builder = SafeXml.newSAXBuilder();
      return builder.build(is).getRootElement();
    }
  }

  public List<String> getRootList(String elementName) {
    List<String> result = new ArrayList<>();
    List<Element> rootList = rootElem.getChildren(elementName);
    for (Element elem : rootList) {
      String location = StringUtils.cleanPath(elem.getTextNormalize());
      if (location.length() > 0)
        result.add(location);
    }
    return result;
  }

  public List<String> getElementList(String elementName, String subElementName) {
    List<String> result = new ArrayList<>();
    Element elem = rootElem.getChild(elementName);
    if (elem == null)
      return result;
    List<Element> rootList = elem.getChildren(subElementName);
    for (Element elem2 : rootList) {
      String location = StringUtils.cleanPath(elem2.getTextNormalize());
      if (location.length() > 0)
        result.add(location);
    }
    return result;
  }

  public String get(String paramName, String defValue) {
    String s = getParam(paramName);
    return (s == null) ? defValue : s;
  }

  public boolean hasElement(String paramName) {
    Element elem = rootElem;
    if (elem == null)
      return false;
    StringTokenizer stoke = new StringTokenizer(paramName, ".");
    while (stoke.hasMoreTokens()) {
      String toke = stoke.nextToken();
      elem = elem.getChild(toke);
      if (null == elem)
        return false;
    }
    return true;
  }

  public boolean getBoolean(String paramName, boolean defValue) {
    String s = getParam(paramName);
    if (s == null)
      return defValue;

    try {
      return Boolean.parseBoolean(s);
    } catch (Exception e) {
      log.error("ThreddsConfig: param " + paramName + " not a boolean: " + e.getMessage());
    }
    return defValue;
  }

  public Boolean getBoolean(String paramName) {
    String s = getParam(paramName);
    if (s == null)
      return null;

    try {
      return Boolean.parseBoolean(s);
    } catch (Exception e) {
      log.error("ThreddsConfig: param " + paramName + " not a boolean: " + e.getMessage());
    }
    return null;
  }

  public long getBytes(String paramName, long defValue) {
    String s = getParam(paramName);
    if (s == null)
      return defValue;

    String num = s;
    try {
      long factor = 1;
      int pos = s.indexOf(' ');
      if (pos > 0) {
        num = s.substring(0, pos);
        String units = s.substring(pos + 1).trim();

        char c = Character.toUpperCase(units.charAt(0));
        if (c == 'K')
          factor = 1000;
        else if (c == 'M')
          factor = 1000 * 1000;
        else if (c == 'G')
          factor = 1000 * 1000 * 1000;
        else if (c == 'T')
          factor = ((long) 1000) * 1000 * 1000 * 1000;
        else if (c == 'P')
          factor = ((long) 1000) * 1000 * 1000 * 1000 * 1000;
      }

      return factor * Long.parseLong(num);

    } catch (Exception e) {
      log.error("ThreddsConfig: param " + paramName + " not a byte count: " + s + " " + e.getMessage());
    }
    return defValue;
  }

  public int getInt(String paramName, int defValue) {
    String s = getParam(paramName);
    if (s == null)
      return defValue;

    try {
      return Integer.parseInt(s);
    } catch (Exception e) {
      log.error("ThreddsConfig: param " + paramName + " not an integer " + e.getMessage());
    }
    return defValue;
  }

  public long getLong(String paramName, long defValue) {
    String s = getParam(paramName);
    if (s == null)
      return defValue;
    try {
      return Long.parseLong(s);
    } catch (Exception e) {
      log.error("ThreddsConfig: param " + paramName + " not a long " + e.getMessage());
    }
    return defValue;
  }

  public int getSeconds(String paramName, int defValue) {
    String s = getParam(paramName);
    if (s == null)
      return defValue;

    try {
      TimeDuration tu = new TimeDuration(s);
      return (int) tu.getValueInSeconds();
    } catch (Exception e) {
      log.error("ThreddsConfig: param " + paramName + " not udunit time " + e.getMessage());
    }
    return defValue;
  }

  /**
   * Get every child of the root element whose name equals this one, ignoring case, for settings that need their
   * attributes or children.
   *
   * @param name the element name
   * @return the matching elements, in document order; empty if there are none, or no configuration file
   */
  public List<Element> getRootChildrenIgnoreCase(String name) {
    return getRootChildrenIgnoreCase(rootElem, name);
  }

  /**
   * Get every child of a root element whose name equals this one, ignoring case.
   *
   * @param root the root element, as {@link #readRootElement} returns it; may be null
   * @param name the element name
   * @return the matching elements, in document order; empty if there are none, or root is null
   */
  public static List<Element> getRootChildrenIgnoreCase(@Nullable Element root, String name) {
    List<Element> result = new ArrayList<>();
    if (root == null)
      return result;
    for (Element child : root.getChildren()) {
      if (child.getName().equalsIgnoreCase(name))
        result.add(child);
    }
    return result;
  }

  private String getParam(String name) {
    Element elem = rootElem;
    if (elem == null)
      return null;
    StringTokenizer stoke = new StringTokenizer(name, ".");
    while (stoke.hasMoreTokens()) {
      String toke = stoke.nextToken();
      elem = elem.getChild(toke);
      if (null == elem)
        return null;
    }
    String text = elem.getText();
    return (text == null) ? null : text.trim();
  }

}

