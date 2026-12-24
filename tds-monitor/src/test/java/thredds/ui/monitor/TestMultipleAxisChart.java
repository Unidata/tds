/*
 * Copyright (c) 2019-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.ui.monitor;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.util.Date;
import java.util.Locale;
import java.util.Random;
import java.util.TimeZone;
import javax.swing.JFrame;
import org.jfree.chart.axis.DateAxis;
import org.jfree.chart.plot.XYPlot;
import org.jfree.data.time.Minute;
import org.jfree.data.time.RegularTimePeriod;
import org.jfree.data.time.TimeSeries;
import org.junit.jupiter.api.Test;
import thredds.logs.LogReader;

public class TestMultipleAxisChart {
  private static final Color[] EXPECTED_COLORS = {Color.black, Color.red, Color.blue, Color.green};

  /**
   * Creates a sample time series that does a random walk from a starting value.
   *
   * @param name the series name.
   * @param base the starting value.
   * @param start the starting period.
   * @param count the number of values to generate.
   * @param random source of the random walk, seeded so the data are the same on every run.
   */
  private static TimeSeries createDataset(String name, double base, RegularTimePeriod start, int count, Random random) {
    TimeSeries series = new TimeSeries(name);
    RegularTimePeriod period = start;
    double value = base;
    for (int i = 0; i < count; i++) {
      series.add(period, value);
      period = period.next();
      value = value * (1 + (random.nextDouble() - 0.495) / 10.0);
    }
    return series;
  }

  /** Four series, the most MultipleAxisChart has colors for. */
  private static MultipleAxisChart createChart() {
    Random random = new Random(42);
    Minute start = new Minute(0, 12, 17, 11, 2026);

    MultipleAxisChart chart = new MultipleAxisChart("Multiple Axis Demo", "Time of Day", "Primary Range Axis",
        createDataset("Series 1", 100.0, start, 200, random));
    chart.addSeries("Range Axis 2", createDataset("Series 2", 1000.0, start, 170, random));
    chart.addSeries("Range Axis 3", createDataset("Series 3", 10000.0, start, 170, random));
    chart.addSeries("Range Axis 4", createDataset("Series 4", 25.0, start, 200, random));
    chart.finish(new Dimension(600, 270));
    return chart;
  }

  @Test
  public void addsOneRangeAxisAndDatasetPerSeries() {
    XYPlot plot = (XYPlot) createChart().chart.getPlot();

    assertThat(plot.getDatasetCount()).isEqualTo(4);
    assertThat(plot.getRangeAxisCount()).isEqualTo(4);

    String[] axisLabels = {"Primary Range Axis", "Range Axis 2", "Range Axis 3", "Range Axis 4"};
    int[] itemCounts = {200, 170, 170, 200};
    for (int i = 0; i < 4; i++) {
      assertThat(plot.getRangeAxis(i).getLabel()).isEqualTo(axisLabels[i]);
      assertThat(plot.getDataset(i).getItemCount(0)).isEqualTo(itemCounts[i]);
      assertThat(plot.getRangeAxisIndex(plot.getRangeAxisForDataset(i))).isEqualTo(i);
    }
  }

  @Test
  public void finishColorsEachSeriesAndItsAxis() {
    XYPlot plot = (XYPlot) createChart().chart.getPlot();

    for (int i = 0; i < 4; i++) {
      assertThat(plot.getRenderer(i).getSeriesPaint(0)).isEqualTo(EXPECTED_COLORS[i]);
      assertThat(plot.getRangeAxis(i).getLabelPaint()).isEqualTo(EXPECTED_COLORS[i]);
      assertThat(plot.getRangeAxis(i).getTickLabelPaint()).isEqualTo(EXPECTED_COLORS[i]);
    }
  }

  @Test
  public void placesAndLabelsTimesInTheGivenZone() {
    TimeZone saved = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
      TimeZone zone = LogReader.LOG_TIME_ZONE;
      Date logged = new Date(java.time.Instant.parse("2026-11-17T12:22:00Z").toEpochMilli());
      TimeSeries series = new TimeSeries("Bytes Sent");
      series.add(new Minute(logged, zone, Locale.US), 1.0);

      MultipleAxisChart chart = new MultipleAxisChart("Access Logs", "window", "Mbytes Sent", series, zone);
      chart.addSeries("Number of Requests", series);
      XYPlot plot = (XYPlot) chart.chart.getPlot();

      assertThat(((DateAxis) plot.getDomainAxis()).getTimeZone()).isEqualTo(zone);
      assertThat(plot.getDataset(0).getXValue(0, 0)).isEqualTo((double) logged.getTime());
      assertThat(plot.getDataset(1).getXValue(0, 0)).isEqualTo((double) logged.getTime());
    } finally {
      TimeZone.setDefault(saved);
    }
  }

  @Test
  public void rendersWithoutDisplay() {
    BufferedImage image = createChart().chart.createBufferedImage(600, 270);

    assertThat(image.getWidth()).isEqualTo(600);
    assertThat(image.getHeight()).isEqualTo(270);
  }

  @Test
  public void showsInFrame() {
    assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display");

    JFrame frame = new JFrame("TestMultipleAxisChart");
    try {
      frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
      frame.getContentPane().add(createChart(), BorderLayout.CENTER);
      frame.setSize(640, 480);
      frame.setVisible(true);
      assertThat(frame.isDisplayable()).isTrue();
    } finally {
      frame.dispose();
    }
  }
}
