/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.logs;

import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.beans.SimpleBeanInfo;
import java.util.Map;

/**
 * A {@code BeanInfo} that keeps all of a bean's properties, as found by reflection, and changes the display names of
 * some of them. {@code ucar.ui.prefs.BeanTable} uses the display name as the column header, so this lets a column
 * header
 * contain characters, such as the micro sign, that cannot appear in a getter name.
 * <p>
 * To use it, add a public subclass named {@code <BeanClass>BeanInfo} next to the bean class, so the
 * {@link Introspector} finds it.
 */
public abstract class DisplayNameBeanInfo extends SimpleBeanInfo {
  private final Class<?> beanClass;
  private final Map<String, String> displayNames;

  /**
   * @param beanClass the bean class this describes
   * @param displayNames property name to display name
   */
  protected DisplayNameBeanInfo(Class<?> beanClass, Map<String, String> displayNames) {
    this.beanClass = beanClass;
    this.displayNames = displayNames;
  }

  @Override
  public PropertyDescriptor[] getPropertyDescriptors() {
    try {
      // IGNORE_IMMEDIATE_BEANINFO: reflect on beanClass itself, rather than coming back here.
      PropertyDescriptor[] properties = Introspector
          .getBeanInfo(beanClass, Object.class, Introspector.IGNORE_IMMEDIATE_BEANINFO).getPropertyDescriptors();
      for (PropertyDescriptor property : properties) {
        String displayName = displayNames.get(property.getName());
        if (displayName != null) {
          property.setDisplayName(displayName);
        }
      }
      return properties;
    } catch (IntrospectionException e) {
      return null; // the Introspector then falls back to plain reflection
    }
  }
}
