/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.ui.monitor;

import com.github.lgooddatepicker.components.DateTimePicker;
import org.jfree.data.time.Minute;
import org.jfree.data.time.TimeSeries;
import thredds.logs.AccessLogParser;
import thredds.logs.AccessLogParser.AccessLog;
import thredds.logs.DisplayNameBeanInfo;
import thredds.logs.LogCategorizer;
import thredds.logs.LogReader;
import ucar.ui.widget.BAMutil;
import ucar.ui.widget.IndependentWindow;
import ucar.ui.widget.PopupMenu;
import ucar.ui.widget.TextHistoryPane;
import ucar.nc2.units.TimeDuration;
import ucar.util.prefs.PreferencesExt;
import ucar.ui.prefs.BeanTable;
import javax.swing.*;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Access Logs in TdsMonitor.
 *
 * @author caron
 * @since Mar 26, 2009
 */
public class AccessLogTable extends JPanel {
  private PreferencesExt prefs;
  private DnsLookup dnsLookup;

  private ucar.ui.prefs.BeanTable logTable, userTable, datarootTable, serviceTable, clientTable;
  private JPanel timeSeriesPanel;

  private ArrayList<AccessLog> completeLogs;
  private ArrayList<AccessLog> restrictLogs;

  private boolean calcUser = true;
  private boolean calcRoot = true;
  private boolean calcService = true;
  private boolean calcClient = true;

  private JTabbedPane tabbedPanel;

  private TextHistoryPane infoTA;
  private IndependentWindow infoWindow;

  private DateTimePicker dateTimePickerStart, dateTimePickerEnd;

  public AccessLogTable(DateTimePicker dateTimePickerStart, DateTimePicker dateTimePickerEnd, PreferencesExt prefs,
      DnsLookup dnsLookup) {
    this.dateTimePickerStart = dateTimePickerStart;
    this.dateTimePickerEnd = dateTimePickerEnd;
    this.prefs = prefs;
    this.dnsLookup = dnsLookup;
    PopupMenu varPopup;

    logTable = new BeanTable(AccessLog.class, (PreferencesExt) prefs.node("Logs"), false);
    logTable.addListSelectionListener(new ListSelectionListener() {
      public void valueChanged(ListSelectionEvent e) {
        AccessLog log = (AccessLog) logTable.getSelectedBean();
        if (log == null)
          return;
        infoTA.setText(log.toString());
        infoWindow.show();
      }
    });
    varPopup = new PopupMenu(logTable.getJTable(), "Options");
    varPopup.addAction("Show", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        AccessLog log = (AccessLog) logTable.getSelectedBean();
        if (log == null)
          return;
        Formatter f = new Formatter();
        log.toString(f);
        infoTA.setText(f.toString());
        infoWindow.show();
      }
    });
    varPopup.addAction("DNS Lookup", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        AccessLog log = (AccessLog) logTable.getSelectedBean();
        if (log == null)
          return;
        try {
          infoTA.setText(log.getIp() + " = " + dnsLookup.reverseDNS(log.getIp()));
        } catch (Exception ee) {
          infoTA.setTextFromStackTrace(ee);
        }
        infoWindow.show();
      }
    });
    varPopup.addAction("Resend URL", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        AccessLog log = (AccessLog) logTable.getSelectedBean();
        if (log == null)
          return;
        String urlString = log.getPath();
        AccessLogTable.this.firePropertyChange("UrlDump", null, "http://" + manager.getServer() + urlString);
      }
    });
    varPopup.addAction("Remove selected logs", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        List all = logTable.getBeans();
        List selected = logTable.getSelectedBeans();
        all.removeAll(selected);
        logTable.setBeans(all);
      }
    });

    userTable = new BeanTable(User.class, (PreferencesExt) prefs.node("LogUser"), false);
    userTable.addListSelectionListener(new ListSelectionListener() {
      public void valueChanged(ListSelectionEvent e) {
        User accum = (User) userTable.getSelectedBean();
        if (accum == null)
          return;
        accum.run();
      }
    });
    PopupMenu varPopupU = new PopupMenu(userTable.getJTable(), "Options");
    varPopupU.addAction("User requests", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        Accum accum = (Accum) userTable.getSelectedBean();
        if (accum == null)
          return;
        logTable.setBeans(accum.logs);
        tabbedPanel.setSelectedIndex(0);
      }
    });

    datarootTable = new BeanTable(Dataroot.class, (PreferencesExt) prefs.node("DataRoot"), false);
    datarootTable.addListSelectionListener(new ListSelectionListener() {
      public void valueChanged(ListSelectionEvent e) {
        Dataroot accum = (Dataroot) datarootTable.getSelectedBean();
        if (accum == null)
          return;
      }
    });
    PopupMenu varPopupR = new PopupMenu(datarootTable.getJTable(), "Options");
    varPopupR.addAction("User requests", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        Accum accum = (Accum) datarootTable.getSelectedBean();
        if (accum == null)
          return;
        logTable.setBeans(accum.logs);
        tabbedPanel.setSelectedIndex(0);
      }
    });

    serviceTable = new BeanTable(Service.class, (PreferencesExt) prefs.node("Service"), false);
    serviceTable.addListSelectionListener(new ListSelectionListener() {
      public void valueChanged(ListSelectionEvent e) {
        Service accum = (Service) serviceTable.getSelectedBean();
        if (accum == null)
          return;
      }
    });
    ucar.ui.widget.PopupMenu varPopupS = new PopupMenu(serviceTable.getJTable(), "Options");
    varPopupS.addAction("User requests", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        Accum accum = (Accum) serviceTable.getSelectedBean();
        if (accum == null)
          return;
        logTable.setBeans(accum.logs);
        tabbedPanel.setSelectedIndex(0);
      }
    });

    clientTable = new BeanTable(Service.class, (PreferencesExt) prefs.node("Service"), false);
    clientTable.addListSelectionListener(new ListSelectionListener() {
      public void valueChanged(ListSelectionEvent e) {
        Client accum = (Client) clientTable.getSelectedBean();
        if (accum == null)
          return;
      }
    });
    ucar.ui.widget.PopupMenu varPopupC = new PopupMenu(clientTable.getJTable(), "Options");
    varPopupC.addAction("User requests", new AbstractAction() {
      public void actionPerformed(ActionEvent e) {
        Accum accum = (Accum) clientTable.getSelectedBean();
        if (accum == null)
          return;
        logTable.setBeans(accum.logs);
        tabbedPanel.setSelectedIndex(0);
      }
    });

    timeSeriesPanel = new JPanel();
    // timeSeriesPanel.setLayout(new GridLayout(2, 2));
    timeSeriesPanel.setLayout(new BorderLayout());

    // the info window
    infoTA = new TextHistoryPane();
    infoWindow = new IndependentWindow("Extra Information", BAMutil.getImage("nj22/NetcdfUI"), infoTA);
    infoWindow.setBounds((Rectangle) prefs.getBean("InfoWindowBounds", new Rectangle(300, 300, 800, 100)));

    // tabbed panes
    tabbedPanel = new JTabbedPane(JTabbedPane.TOP);
    tabbedPanel.addTab("LogTable", logTable);
    tabbedPanel.addTab("User", userTable);
    tabbedPanel.addTab("DataRoot", datarootTable);
    tabbedPanel.addTab("Service", serviceTable);
    tabbedPanel.addTab("Client", clientTable);
    tabbedPanel.addTab("TimeSeries", timeSeriesPanel);
    tabbedPanel.setSelectedIndex(0);

    tabbedPanel.addChangeListener(e -> {
      java.util.ArrayList<AccessLog> useBeans = (java.util.ArrayList<AccessLog>) logTable.getBeans();

      int idx = tabbedPanel.getSelectedIndex();
      String title = tabbedPanel.getTitleAt(idx);
      if (title.equals("User"))
        initUserLogs(useBeans);
      if (title.equals("DataRoot"))
        initDatarootLogs(useBeans);
      if (title.equals("Service"))
        initServiceLogs(useBeans);
      if (title.equals("Client"))
        initClientLogs(useBeans);
      if (title.equals("TimeSeries"))
        showTimeSeriesAll(useBeans);
    });

    setLayout(new BorderLayout());
    // add(topPanel, BorderLayout.NORTH);
    add(tabbedPanel, BorderLayout.CENTER);
  }

  public void exit() {
    if (executor != null)
      executor.shutdownNow();

    logTable.saveState(false);
    userTable.saveState(false);
    datarootTable.saveState(false);
    serviceTable.saveState(false);
    clientTable.saveState(false);
    prefs.putBeanObject("InfoWindowBounds", infoWindow.getBounds());
  }


  private SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss");
  private LogLocalManager manager;
  private java.util.List<LogLocalManager.FileDateRange> accessLogFiles;

  public void setLocalManager(LogLocalManager manager) {
    this.manager = manager;

    LogCategorizer.setRoots(manager.getRoots());
  }

  void showLogs(LogReader.LogFilter filter) {
    Date start = null, end = null;
    try {
      start = Date.from(dateTimePickerStart.getDateTimeStrict().atZone(LogReader.LOG_TIME_ZONE.toZoneId()).toInstant());
      end = Date.from(dateTimePickerEnd.getDateTimeStrict().atZone(LogReader.LOG_TIME_ZONE.toZoneId()).toInstant());
      accessLogFiles = manager.getLocalFiles(start, end);
    } catch (Exception e) {
      e.printStackTrace();
      accessLogFiles = manager.getLocalFiles(null, null);
    }

    LogReader reader = new LogReader(new AccessLogParser());
    completeLogs = new ArrayList<>(30000);

    if ((start != null) && (end != null))
      filter = new LogReader.DateFilter(start.getTime(), end.getTime(), filter);

    try {
      long startElapsed = System.nanoTime();
      LogReader.Stats stats = new LogReader.Stats();

      for (LogLocalManager.FileDateRange fdr : accessLogFiles)
        reader.scanLogFile(fdr.f, new MyClosure(completeLogs), filter, stats);

      long elapsedTime = System.nanoTime() - startElapsed;
      System.out.printf(" setLogFile total= %d passed=%d%n", stats.total, stats.passed);
      System.out.printf(" elapsed=%f msecs %n", elapsedTime / (1000 * 1000.0));

    } catch (IOException ioe) {
      ioe.printStackTrace();
      return;
    }

    resetLogs();
  }

  void showInfo(Formatter f) {
    f.format(" Current time =   %s%n%n", new Date().toString());

    int n = 0;
    if (completeLogs != null) {
      n = completeLogs.size();
      f.format("Complete logs n=%d%n", n);
      f.format("  first log date= %s%n", completeLogs.get(0).getDate());
      f.format("   last log date= %s%n", completeLogs.get(n - 1).getDate());
    }
    List restrict = logTable.getBeans();
    if (restrict != null && (restrict.size() != n)) {
      f.format("%nRestricted logs n=%d%n", restrict.size());
    }
    if (accessLogFiles != null) {
      f.format("%nFiles used%n");
      for (LogLocalManager.FileDateRange fdr : accessLogFiles) {
        f.format(" %s [%s,%s]%n", fdr.f.getName(), fdr.start, fdr.end);
      }
    }
  }

  void resetLogs() {
    logTable.setBeans(completeLogs);
    tabbedPanel.setSelectedIndex(0);

    userTable.setBeans(new ArrayList());
    datarootTable.setBeans(new ArrayList());
    calcUser = true;
    calcRoot = true;
    calcService = true;
    calcClient = true;
    restrictLogs = completeLogs;

    /*
     * int n = completeLogs.size();
     * if (n > 0) {
     * startDateField.setText(completeLogs.get(0).getDate());
     * endDateField.setText(completeLogs.get(n-1).getDate());
     * }
     */
  }

  void restrictLogs(String restrict) {

    restrictLogs = new ArrayList<>(1000);
    for (AccessLog log : completeLogs) {
      String ip = log.getIp();
      if (ip.startsWith(restrict))
        continue;
      restrictLogs.add(log);
    }

    logTable.setBeans(restrictLogs);
    tabbedPanel.setSelectedIndex(0);

    userTable.setBeans(new ArrayList());
    datarootTable.setBeans(new ArrayList());
    calcUser = true;
    calcRoot = true;
    calcService = true;
    calcClient = true;
  }

  ////////////////////////////////////////////////////////

  static class MyClosure implements LogReader.Closure {
    ArrayList<AccessLog> logs;

    MyClosure(ArrayList<AccessLog> logs) {
      this.logs = logs;
    }

    public void process(LogReader.Log log) {
      logs.add((AccessLog) log); // AccessLogParser makes only AccessLog
    }
  }

  ////////////////////////////////////////////////

  /** Totals for a group of access log entries. Times are in microseconds, as Tomcat logs {@code %D}. */
  public static class Accum {
    public String getName() {
      return name;
    }

    /** Total time of the requests that logged one, or -1 if none did (Tomcat's default pattern has no time). */
    public long getMicrosecs() {
      return (timedCount == 0) ? -1 : microsecs;
    }

    /** Average time of the requests that logged one, or -1 if none did. */
    public long getMicrosecsPerRequest() {
      return (timedCount == 0) ? -1 : microsecs / timedCount;
    }

    public long getKbytes() {
      return bytes / 1000;
    }

    public int getCount() {
      return count;
    }

    ArrayList<AccessLog> logs = new ArrayList<>(100);
    String name;
    long microsecs; // total of the logged times
    long bytes;
    int count; // all requests
    int timedCount; // requests that logged a time

    public Accum() {}

    Accum(String name) {
      this.name = name;
    }

    void add(AccessLog log) {
      logs.add(log);
      count++;
      bytes += log.getBytes();
      if (log.getMicrosecs() >= 0) { // -1: no time logged
        microsecs += log.getMicrosecs();
        timedCount++;
      }
    }
  }

  /** Shows the time columns of the {@link Accum} tables as "µsecs". Found by the {@link java.beans.Introspector}. */
  public static class AccumBeanInfo extends DisplayNameBeanInfo {
    public AccumBeanInfo() {
      super(Accum.class, Map.of("microsecs", AccessLogParser.MICROSECS, "microsecsPerRequest",
          AccessLogParser.MICROSECS + "PerRequest"));
    }
  }


  public class User extends Accum implements Runnable {
    String ip, namer;

    public String getIp() {
      return ip;
    }

    public String getNameReverse() {
      if (name != null && namer == null) {
        StringBuilder sbuff = new StringBuilder();
        String[] p = name.split("\\.");
        for (int i = p.length - 1; i >= 0; i--) {
          sbuff.append(p[i]);
          if (i != 0)
            sbuff.append('.');
        }
        namer = sbuff.toString();
      }
      return namer;
    }

    public User() {}

    User(String ip) {
      this.ip = ip;
    }

    public void run() {
      if (name != null)
        return;
      try {
        long startElapsed = System.nanoTime();
        name = dnsLookup.reverseDNS(ip);
        long elapsedTime = System.nanoTime() - startElapsed;
        if (showDNStime)
          System.out.printf(" reverseDNS took=%f msecs %n", elapsedTime / (1000 * 1000.0));
      } catch (Throwable e) {
        name = e.getMessage();
      }
    }
  }

  public class Client extends Accum {

    public Client() {}

    Client(String client) {
      super(client);
    }

  }

  void initClientLogs(ArrayList<AccessLog> logs) {
    if (!calcClient)
      return;
    if (logs == null)
      return;

    HashMap<String, Client> map = new HashMap<>();

    for (AccessLog log : logs) {
      String clientName = log.getClient();
      if (clientName == null)
        clientName = "";
      Client accum = map.get(clientName);
      if (accum == null) {
        accum = new Client(clientName);
        map.put(clientName, accum);
      }
      accum.add(log);
    }

    clientTable.setBeans(new ArrayList(map.values()));
    calcClient = false;
  }

  private boolean showDNStime;

  void initUserLogs(ArrayList<AccessLog> logs) {
    if (!calcUser)
      return;
    if (logs == null)
      return;

    HashMap<String, User> map = new HashMap<>();

    for (AccessLog log : logs) {
      User accum = map.get(log.getIp());
      if (accum == null) {
        accum = new User(log.getIp());
        map.put(log.getIp(), accum);
      }
      accum.add(log);
    }

    userTable.setBeans(new ArrayList(map.values()));
    calcUser = false;
  }

  private ExecutorService executor;

  void showDNS() {

    if (null == executor)
      executor = Executors.newFixedThreadPool(3); // number of threads
    ArrayList<User> accums = (ArrayList<User>) userTable.getBeans();
    for (User a : accums) {
      executor.execute(a);
    }

    /*
     * boolean ok = false;
     * try {
     * ok = executor.awaitTermination(3, TimeUnit.SECONDS);
     * } catch (InterruptedException e) {
     * e.printStackTrace(); //To change body of catch statement use File | Settings | File Templates.
     * }
     * long elapsedTime = System.nanoTime() - startElapsed;
     * System.out.printf(" reverseDNS took=%f msecs ok=%s %n", elapsedTime / (1000 * 1000.0), ok);
     */
  }

  ////////////////////////////////////////////////

  public class Dataroot extends Accum {
    public Dataroot() {}

    Dataroot(String name) {
      super(name);
    }

  }

  void initDatarootLogs(ArrayList<AccessLog> logs) {
    if (!calcRoot)
      return;
    if (logs == null)
      return;

    HashMap<String, Dataroot> map = new HashMap<>();

    for (AccessLog log : logs) {
      String path = log.getPath();
      if (path == null)
        continue;
      String dataRoot = LogCategorizer.getDataroot(path, log.getStatus());
      Dataroot accum = map.get(dataRoot);
      if (accum == null) {
        accum = new Dataroot(dataRoot);
        map.put(dataRoot, accum);
      }
      accum.add(log);
    }

    datarootTable.setBeans(new ArrayList<>(map.values()));
    calcRoot = false;
  }

  ////////////////////////////////////////////////

  public class Service extends Accum {

    public Service() {}

    Service(String name) {
      super(name);
    }
  }

  void initServiceLogs(ArrayList<AccessLog> logs) {
    if (!calcService)
      return;
    if (logs == null)
      return;

    HashMap<String, Service> map = new HashMap<>();

    for (AccessLog log : logs) {
      String path = log.getPath();
      if (path == null) {
        System.out.printf("FAIL %s%n", log);
        continue;
      }
      String service = LogCategorizer.getService(path);
      Service accum = map.get(service);
      if (accum == null) {
        accum = new Service(service);
        map.put(service, accum);
      }
      accum.add(log);
    }

    serviceTable.setBeans(new ArrayList<>(map.values()));
    calcService = false;
  }

  //////////////////

  // construct the TImeSeries plot for the list of logs passed in

  private void showTimeSeriesAll(java.util.List<AccessLog> logs) {
    TimeSeries bytesSentData = new TimeSeries("Bytes Sent", Minute.class);
    TimeSeries timeTookData = new TimeSeries("Average Latency", Minute.class);
    TimeSeries nreqData = new TimeSeries("Number of Requests", Minute.class);

    String intervalS = "5 minute"; // interval.getText().trim();
    // if (intervalS.length() == 0) intervalS = "5 minute";
    long period = 1000 * 60 * 5;
    try {
      TimeDuration tu = new TimeDuration(intervalS);
      period = (long) (1000 * tu.getValueInSeconds());
    } catch (Exception e) {
      System.out.printf("Illegal Time interval=%s %n", intervalS);
    }

    boolean anyTimed = fillTimeSeries(logs, period, bytesSentData, timeTookData, nreqData);

    MultipleAxisChart mc = new MultipleAxisChart("Access Logs", intervalS + " window", "Mbytes Sent", bytesSentData,
        LogReader.LOG_TIME_ZONE);
    mc.addSeries("Number of Requests", nreqData);
    if (anyTimed) // logs in Tomcat's default pattern have no times
      mc.addSeries("Average Latency (secs)", timeTookData);
    mc.finish(new java.awt.Dimension(1000, 1000));

    // MultipleAxisChart mc = new MultipleAxisChart("Bytes Sent", "5 min average", "Mbytes/sec", bytesSentData);
    // Chart c2 = new Chart("Average Latency", "5 min average", "Millisecs", timeTookData);
    // Chart c3 = new Chart("Number of Requests/sec", "5 min average", "", nreqData);

    timeSeriesPanel.removeAll();
    timeSeriesPanel.add(mc);
  }

  /**
   * Adds one point per window of {@code period} milliseconds to each series. Latency is averaged over the requests that
   * logged a time; a window with none gets no latency value, which leaves a gap in the line.
   *
   * @return true if any request logged a time
   */
  static boolean fillTimeSeries(List<AccessLog> logs, long period, TimeSeries bytesSentData, TimeSeries timeTookData,
      TimeSeries nreqData) {
    long current = 0;
    long bytes = 0;
    long timeTook = 0;
    long total_count = 0;
    long count = 0;
    long timedCount = 0;
    boolean anyTimed = false;
    for (AccessLog log : logs) {
      long msecs = log.date;
      if (msecs - current > period) {
        if (current > 0) {
          total_count += count;
          addPoint(bytesSentData, timeTookData, nreqData, new Date(current), bytes, count, timeTook, timedCount);
        }
        bytes = 0;
        count = 0;
        timeTook = 0;
        timedCount = 0;
        current = msecs;
      }
      bytes += log.getBytes();
      count++;
      if (log.getMicrosecs() >= 0) { // -1: no time logged
        timeTook += log.getMicrosecs();
        timedCount++;
        anyTimed = true;
      }
    }
    if (count > 0)
      addPoint(bytesSentData, timeTookData, nreqData, new Date(current), bytes, count, timeTook, timedCount);
    total_count += count;
    System.out.printf("showTimeSeriesAll: total_count = %d logs = %d%n", total_count, logs.size());
    return anyTimed;
  }

  private static void addPoint(TimeSeries bytesSentData, TimeSeries timeTookData, TimeSeries nreqData, Date date,
      long bytes, long count, long timeTook, long timedCount) {

    // the times are kept as logged, so place them in the log time zone, not this machine's
    Minute minute = new Minute(date, LogReader.LOG_TIME_ZONE, Locale.US);
    bytesSentData.add(minute, bytes / 1000. / 1000.);
    // average over the requests that logged a time, in seconds; none: no value, a gap in the line
    Double latency = (timedCount == 0) ? null : (double) timeTook / timedCount / 1.0e6;
    timeTookData.add(minute, latency);
    nreqData.add(minute, (double) count);
  }


}
