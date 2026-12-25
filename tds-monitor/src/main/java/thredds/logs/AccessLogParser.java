/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.logs;

import com.google.re2j.Matcher;
import com.google.re2j.Pattern;
import java.util.Date;
import java.io.BufferedReader;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Map;

/**
 * Read TDS access logs
 *
 * @author caron
 * @since Apr 10, 2008
 */
public class AccessLogParser implements LogReader.LogParser {

  /**
   * One Tomcat access log entry. The last field of the recommended {@code AccessLogValve} pattern is {@code %D}, which
   * Tomcat 10.0 and later log in microseconds.
   */
  public static class AccessLog extends LogReader.Log {
    long microsecs;

    /** Time taken to process the request, in microseconds, or -1 if the log has no time field. */
    public long getMicrosecs() {
      return microsecs;
    }

    @Override
    long took() {
      return microsecs;
    }

    @Override
    String tookUnit() {
      return MICROSECS;
    }
  }

  /** The unit shown for access-log times: the micro sign followed by "secs". */
  public static final String MICROSECS = LogReader.MICRO + "secs";

  /** Shows the {@code microsecs} property as "µsecs" in bean tables. Found by the {@link java.beans.Introspector}. */
  public static class AccessLogBeanInfo extends DisplayNameBeanInfo {
    public AccessLogBeanInfo() {
      super(AccessLog.class, Map.of("microsecs", MICROSECS));
    }
  }

  ///////////////////////////////////////////////////////
  // log reading

  // sample
  // 1 2 3 4 5 6 7 8 9
  // 128.117.140.75 - - [02/May/2008:00:46:26 -0600] "HEAD
  // /thredds/dodsC/model/NCEP/DGEX/CONUS_12km/DGEX_CONUS_12km_20080501_1800.grib2.dds HTTP/1.1" 200 - "null"
  // "Java/1.6.0_05" 21
  // 24.18.236.132 - - [04/Feb/2011:17:49:03 -0700] "GET
  // /thredds/fileServer//nexrad/level3/N0R/YUX/20110205/Level3_YUX_N0R_20110205_0011.nids " 200 10409 "-" "-" 17

  // an access log without the extra fields at the end
  // 1 2 3 4 5 6 5 6 7 8 9
  // 127.0.0.1 - - [17/Jun/2015:13:48:32 -0600] "GET /thredds/ HTTP/1.1" 302 -

  // 30/Sep/2009:23:50:47 -0600
  // The offset is not read: the time is kept as logged (see LogReader.LOG_TIME_ZONE).
  private SimpleDateFormat formatFrom = LogReader.logDateFormat("dd/MMM/yyyy:HH:mm:ss");

  // Fallback regexes, used only for lines the field scanner (scanLine) does not take. RE2/J matching is slow, but
  // always takes linear time, whatever a line contains.
  static Pattern regPattern =
      // 1 2 3 4 5 6 7 8 9 5 6 7 8 9
      Pattern.compile("^(\\S+) - (.*) \\[(.*)] \"(.*)\" (\\d+) ([\\-\\d]+) \"(.*)\" \"(.*)\" (\\d+)");

  // pattern without the extra fields at the end 1 2 3 4 5 6 5 6 7 8 9
  private static Pattern regPattern2 = Pattern.compile("^(\\S+) - (.*) \\[(.*)] \"(.*)\" (\\d+) ([\\-\\d]+)");

  public LogReader.Log nextLog(BufferedReader dataIS) throws IOException {
    String line = dataIS.readLine();
    if (line == null)
      return null;
    LogReader.Log resultLog = parseLog(line);
    if (resultLog != null) {
      return resultLog;
    } else {
      // todo: FIX ME...no likey recursy.
      return nextLog(dataIS);
    }
  }

  AccessLog parseLog(String line) throws IOException {
    try {
      AccessLog log = scanLine(line);
      if (log != null)
        return log;

      // the enhanced log
      Matcher m = regPattern.matcher(line);
      if (m.matches()) {
        log = new AccessLog();
        setFields(log, m.group(1), m.group(3), m.group(4), m.group(5), m.group(6));
        log.referrer = m.group(7);
        log.client = m.group(8);
        log.microsecs = parseLong(m.group(9));
        return log;
      }

      // the non-enhanced log
      m = regPattern2.matcher(line);
      if (m.matches()) {
        log = new AccessLog();
        setFields(log, m.group(1), m.group(3), m.group(4), m.group(5), m.group(6));
        log.referrer = "-";
        log.client = "-";
        log.microsecs = -1;
        return log;
      }

    } catch (Exception e) {
      e.printStackTrace();
      System.out.println("Cant parse " + line);
    }
    return null;
  }

  /**
   * Splits a line in either access log pattern by finding its delimiters, without a regex. It takes only lines whose
   * split is certain: the one host field, one '[' and one ']' before the request, and exactly 6 double quotes (enhanced
   * pattern) or 2 (default pattern), so no field contains a delimiter. The regexes would split such a line the same
   * way.
   * Any other line returns null and is left to the regexes.
   *
   * @return the entry, or null if the line is not one this scanner takes
   */
  AccessLog scanLine(String line) {
    // host: up to the first space, with no other whitespace (the regexes' \S+), then " - "
    int sp = line.indexOf(' ');
    if (sp <= 0 || !line.startsWith(" - ", sp))
      return null;
    for (int i = 0; i < sp; i++) {
      if (Character.isWhitespace(line.charAt(i)))
        return null;
    }

    // the request, in the first pair of quotes, preceded by "] "
    int q1 = line.indexOf('"', sp);
    if (q1 < 0)
      return null;
    int q2 = line.indexOf('"', q1 + 1);
    if (q2 < 0 || q1 < sp + 6 || line.charAt(q1 - 1) != ' ' || line.charAt(q1 - 2) != ']')
      return null;

    // the date, in the only brackets before the request, preceded by " "
    int rb = q1 - 2;
    int lb = line.indexOf('[', sp);
    if (lb < sp + 4 || lb > rb || line.charAt(lb - 1) != ' ')
      return null;
    boolean otherBrackets = line.lastIndexOf('[', lb - 1) >= 0 || line.indexOf(']', lb) != rb;
    int secondOpen = line.indexOf('[', lb + 1);
    if (otherBrackets || (secondOpen >= 0 && secondOpen < rb))
      return null;

    int q3 = line.indexOf('"', q2 + 1);
    int statusStart = q2 + 2;
    if (q2 + 1 >= line.length() || line.charAt(q2 + 1) != ' ')
      return null;
    int statusEnd = line.indexOf(' ', statusStart);
    if (statusEnd < 0 || !isDigits(line, statusStart, statusEnd))
      return null;
    int bytesStart = statusEnd + 1;

    AccessLog log = new AccessLog();
    if (q3 < 0) {
      // default pattern: ..." status bytes
      if (!isBytes(line, bytesStart, line.length()))
        return null;
      setFields(log, line.substring(0, sp), line.substring(lb + 1, rb), line.substring(q1 + 1, q2),
          line.substring(statusStart, statusEnd), line.substring(bytesStart));
      log.referrer = "-";
      log.client = "-";
      log.microsecs = -1;
      return log;
    }

    // enhanced pattern: ..." status bytes "referer" "agent" microsecs
    int q4 = line.indexOf('"', q3 + 1);
    if (q4 < 0 || q4 + 2 >= line.length() || line.charAt(q4 + 1) != ' ' || line.charAt(q4 + 2) != '"')
      return null;
    int q5 = q4 + 2;
    int q6 = line.indexOf('"', q5 + 1);
    if (q6 < 0 || line.indexOf('"', q6 + 1) >= 0)
      return null;
    int bytesEnd = q3 - 1;
    if (bytesEnd < bytesStart || line.charAt(bytesEnd) != ' ' || !isBytes(line, bytesStart, bytesEnd))
      return null;
    int microsStart = q6 + 2;
    if (microsStart > line.length() || line.charAt(q6 + 1) != ' ' || !isDigits(line, microsStart, line.length()))
      return null;

    setFields(log, line.substring(0, sp), line.substring(lb + 1, rb), line.substring(q1 + 1, q2),
        line.substring(statusStart, statusEnd), line.substring(bytesStart, bytesEnd));
    log.referrer = line.substring(q3 + 1, q4);
    log.client = line.substring(q5 + 1, q6);
    log.microsecs = Long.parseLong(line, microsStart, line.length(), 10);
    return log;
  }

  /** Sets the fields common to both patterns. */
  private void setFields(AccessLog log, String ip, String date, String request, String status, String bytes) {
    log.ip = ip;
    log.date = convertDate(date);
    log.returnCode = parse(status);
    log.sizeBytes = parseLong(bytes);

    String[] reqss = request.split(" ");
    if (reqss.length == 3) {
      log.verb = reqss[0].intern();
      log.path = reqss[1];
      log.http = reqss[2].intern();

    } else if (reqss.length == 2) { // no HTTP/1.x
      log.verb = reqss[0].intern();
      log.path = reqss[1];
    }
  }

  /** True if line[start, end) is one or more ASCII digits, as the regexes' \d+ requires. */
  private static boolean isDigits(String line, int start, int end) {
    if (start >= end)
      return false;
    for (int i = start; i < end; i++) {
      char c = line.charAt(i);
      if (c < '0' || c > '9')
        return false;
    }
    return true;
  }

  /** True if line[start, end) is one or more digits or '-', as the regexes' [\-\d]+ requires. */
  private static boolean isBytes(String line, int start, int end) {
    if (start >= end)
      return false;
    for (int i = start; i < end; i++) {
      char c = line.charAt(i);
      if ((c < '0' || c > '9') && c != '-')
        return false;
    }
    return true;
  }

  private long convertDate(String accessDateFormat) {
    // 30/Sep/2009:23:50:47 -0600
    try {
      Date d = formatFrom.parse(accessDateFormat);
      return d.getTime(); // formatTo.toDateTimeStringISO(d);
    } catch (Throwable t) {
      System.out.printf("Bad date format = %s err = %s%n", accessDateFormat, t.getMessage());
    }
    return -1;
  }

  private int parse(String s) {
    if (s.equals("-"))
      return 0;
    return Integer.parseInt(s);
  }

  private long parseLong(String s) {
    if (s.equals("-"))
      return 0;
    return Long.parseLong(s);
  }

}
