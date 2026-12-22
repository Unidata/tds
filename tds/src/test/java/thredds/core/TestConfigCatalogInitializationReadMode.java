/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.core;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import thredds.core.ConfigCatalogInitialization.ReadMode;

/**
 * A new tracker database starts out empty, so it must be filled from every catalog. Otherwise ReadMode.check skips
 * the catalogs that did not change, and their datasets lose restrictAccess, ncml and declared services.
 */
public class TestConfigCatalogInitializationReadMode {

  @Test
  public void shouldReadAllCatalogsWhenTrackerFormatChanged() {
    for (ReadMode requested : ReadMode.values()) {
      assertThat(ConfigCatalogInitialization.startupReadMode(requested, true)).isEqualTo(ReadMode.always);
    }
  }

  @Test
  public void shouldKeepRequestedReadModeWhenTrackerFormatIsUnchanged() {
    for (ReadMode requested : ReadMode.values()) {
      assertThat(ConfigCatalogInitialization.startupReadMode(requested, false)).isEqualTo(requested);
    }
  }
}
