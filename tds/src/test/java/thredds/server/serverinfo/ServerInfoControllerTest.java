/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.serverinfo;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.ModelAndView;
import thredds.mock.web.MockTdsContextLoader;
import thredds.server.config.TdsServerInfoBean;
import ucar.unidata.util.test.category.NeedsContentRoot;
import java.lang.invoke.MethodHandles;

import static com.google.common.truth.Truth.assertThat;
import static org.springframework.test.web.ModelAndViewAssert.assertAndReturnModelAttributeOfType;
import static org.springframework.test.web.ModelAndViewAssert.assertViewName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

@WebAppConfiguration
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsContentRoot
public class ServerInfoControllerTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private WebApplicationContext wac;

  private MockMvc mockMvc;
  private RequestBuilder requestBuilder;


  @BeforeEach
  public void setUpTdsContext() {
    mockMvc = MockMvcBuilders.webAppContextSetup(this.wac).build();
  }

  @Test
  public void serverInfoHTMLRequestTest() throws Exception {
    requestBuilder = MockMvcRequestBuilders.get("/info/serverInfo.html");
    MvcResult mvc = this.mockMvc.perform(requestBuilder).andReturn();
    assertThat(mvc.getResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    checkModelAndView(mvc.getModelAndView(), "thredds/server/serverinfo/serverInfo_html");
  }

  @Test
  public void serverInfoXMLRequestTest() throws Exception {
    requestBuilder = MockMvcRequestBuilders.get("/info/serverInfo.xml");
    MvcResult mvc = this.mockMvc.perform(requestBuilder).andReturn();
    assertThat(mvc.getResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    checkModelAndView(mvc.getModelAndView(), "thredds/server/serverinfo/serverInfo_xml");
  }

  @Test
  public void serverVersionRequestTest() throws Exception {
    requestBuilder = MockMvcRequestBuilders.get("/info/serverVersion.txt");
    MvcResult mvc = this.mockMvc.perform(requestBuilder).andReturn();
    assertThat(mvc.getResponse().getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    checkModelAndView(mvc.getModelAndView(), "thredds/server/serverinfo/serverVersion_txt");
  }

  private void checkModelAndView(ModelAndView mv, String view) {
    assertViewName(mv, view);
    assertAndReturnModelAttributeOfType(mv, "serverInfo", TdsServerInfoBean.class);
    assertAndReturnModelAttributeOfType(mv, "webappVersion", String.class);
    assertAndReturnModelAttributeOfType(mv, "webappName", String.class);
    assertAndReturnModelAttributeOfType(mv, "webappVersionBuildDate", String.class);
  }

}
