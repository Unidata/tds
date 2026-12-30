/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.admin;

import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import thredds.server.config.TdsContext;
import thredds.servlet.restrict.TrustedNetworks;
import thredds.util.ContentType;

/**
 * Reload the trusted networks for restricted datasets from threddsConfig.xml without restarting the TDS.
 * <p>
 * {@code POST /admin/trustedNetworks/reload} rereads the file on disk, and any file of networks it names, and returns a
 * plain-text report. The request carries no configuration: changing which networks are trusted still requires write
 * access to threddsConfig.xml, or to the file of networks.
 * Like every page under {@code /admin/}, it requires the {@code tdsConfig} role and HTTPS (see web.xml). It accepts
 * only POST, so that a link or an image in a web page cannot trigger it.
 *
 * @see TrustedNetworks#reload
 */
@Controller
@RequestMapping("/admin/trustedNetworks")
public class AdminTrustedNetworksController {

  @Autowired
  private TdsContext tdsContext;

  @Autowired
  private TrustedNetworks trustedNetworks;

  @RequestMapping(value = "/reload", method = RequestMethod.POST)
  public ResponseEntity<String> reload(HttpServletRequest req) {
    File configFile = new File(tdsContext.getThreddsDirectory(), tdsContext.getConfigFileProperty());
    String user = req.getRemoteUser() == null ? "-" : req.getRemoteUser();
    String requestedBy = "user=" + user + " remote=" + req.getRemoteAddr();

    TrustedNetworks.ReloadResult result =
        trustedNetworks.reload(configFile, tdsContext.getThreddsDirectory(), requestedBy);

    HttpHeaders headers = new HttpHeaders();
    headers.set(ContentType.HEADER, ContentType.text.getContentHeader());
    headers.setCacheControl("no-store");
    return new ResponseEntity<>(result.toText(), headers, HttpStatus.OK);
  }
}
