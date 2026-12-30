/*
 * Copyright (c) 1998-2026 John Caron and University Corporation for Atmospheric Research/Unidata
 * See LICENSE.txt for license information.
 */

package thredds.core;

import com.coverity.security.Escape;
import org.jdom2.Attribute;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import thredds.client.catalog.ServiceType;
import thredds.core.DataRootManager.DataRootMatch;
import thredds.featurecollection.FeatureCollectionCache;
import thredds.featurecollection.InvDatasetFeatureCollection;
import thredds.server.admin.DebugCommands;
import thredds.server.catalog.DatasetPaths;
import thredds.server.catalog.FeatureCollectionRef;
import thredds.server.catalog.tracker.DatasetTracker;
import thredds.server.exception.ServiceNotAllowed;
import thredds.servlet.DatasetSource;
import thredds.servlet.ServletUtil;
import thredds.servlet.restrict.Authorizer;
import thredds.servlet.restrict.TrustedNetworks;
import thredds.util.TdsPathUtils;
import ucar.nc2.NetcdfFile;
import ucar.nc2.constants.FeatureType;
import ucar.nc2.dataset.DatasetUrl;
import ucar.nc2.dataset.NetcdfDataset;
import ucar.nc2.dataset.NetcdfDatasets;
import ucar.nc2.dt.grid.GridDataset;
import ucar.nc2.ft.FeatureDatasetFactoryManager;
import ucar.nc2.ft.FeatureDatasetPoint;
import ucar.nc2.ft2.coverage.CoverageDatasetFactory;
import ucar.nc2.ft2.coverage.FeatureDatasetCoverage;
import ucar.nc2.ft2.coverage.adapter.DtCoverageAdapter;
import ucar.nc2.ft2.coverage.adapter.DtCoverageDataset;
import ucar.nc2.ft2.simpgeometry.SimpleGeometryFeatureDataset;
import ucar.nc2.ft2.coverage.CoverageCollection;
import ucar.nc2.internal.ncml.NcmlReader;
import ucar.nc2.util.Optional;
import ucar.nc2.util.cache.FileFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.StringReader;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Formatter;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Provides an API to obtain the various Dataset objects, given the request Path.
 * <p>
 * Need to rethink return type - using null to mean many things
 *
 * @author caron
 * @since 1/23/2015
 *
 *        This needs revision to separate out the url path stuff from the more general
 *        file stuff.
 */
@Component
public class DatasetManager implements InitializingBean {
  static private final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DatasetManager.class);
  static final boolean debugResourceControl = false;

  @Autowired
  private DataRootManager dataRootManager;

  @Autowired
  private AllowedServices allowedServices;

  @Autowired
  private FeatureCollectionCache featureCollectionCache;

  @Autowired
  @Qualifier("restrictedDatasetAuthorizer")
  private Authorizer restrictedDatasetAuthorizer;

  @Autowired
  private TrustedNetworks trustedNetworks;

  @Autowired
  private DebugCommands debugCommands;

  // injected by catalogInitializer, when catalogs are reread
  private DatasetTracker datasetTracker;

  // list of dataset sources. note we have to search this each call to getNetcdfFile - most requests (!)
  // possible change to one global hash table request
  private ArrayList<DatasetSource> datasetSources = new ArrayList<>();

  // controls whether or not we use the new builder api of netCDF-Java
  // note: will always use new stuff when accessing object stores
  private static final boolean useNetcdfJavaBuilders = true;

  @Override
  public void afterPropertiesSet() throws Exception {
    TdsRequestedDataset.setDatasetManager(this); // LOOK why not autowire this ? maybe because static ??
    makeDebugActions();
  }

  public void setDatasetTracker(DatasetTracker datasetTracker) {
    if (this.datasetTracker != null) {
      try {
        this.datasetTracker.close();
      } catch (IOException e) {
        log.error("Cant close datasetTracker ", e);
      }
    }
    this.datasetTracker = datasetTracker;
  }

  public boolean useNetcdfJavaBuilders() {
    return this.useNetcdfJavaBuilders;
  }

  public DatasetManager() {}

  public String getLocationFromRequestPath(String reqPath) {
    return dataRootManager.getLocationFromRequestPath(reqPath);
  }

  public String getLocationFromNcml(String reqPath) {
    final String ncml = datasetTracker.findNcml(DatasetPaths.canonical(reqPath));
    return ncml != null ? NcmlReader.getLocationFromNcml(ncml) : null;
  }

  public static boolean isLocationObjectStore(String location) {
    return location != null ? (location.startsWith("cdms3:") || location.startsWith("s3:")) : false;
  }

  ///////////////////////////////////////////////////////////////////////////////////////////////////////////////


  // used only for the case of Dataset (not DatasetScan) that have an NcML element inside.
  // This makes the NcML dataset the target of the server.
  private static class NcmlFileFactory implements FileFactory {
    private String ncml;

    NcmlFileFactory(String ncml) {
      this.ncml = ncml;
    }

    public NetcdfFile open(DatasetUrl durl, int buffer_size, ucar.nc2.util.CancelTask cancelTask, Object spiObject)
        throws IOException {
      return NetcdfDatasets.openNcmlDataset(new StringReader(ncml), durl.getTrueurl(), cancelTask);
    }
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public NetcdfFile openNetcdfFile(HttpServletRequest req, HttpServletResponse res, String reqPath) throws IOException {
    return openNetcdfFile(req, res, reqPath, null);
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public NetcdfFile openNetcdfFile(HttpServletRequest req, HttpServletResponse res, String reqPath,
      @Nullable StandardService service) throws IOException {
    if (log.isDebugEnabled())
      log.debug("DatasetHandler wants " + reqPath);

    if (reqPath == null)
      return null;

    if (reqPath.startsWith("/"))
      reqPath = reqPath.substring(1);

    // see if its under resource control
    if (!resourceControlOk(req, res, reqPath))
      return null;

    // See if the config catalog declares this service for this dataset
    checkServiceControl(service, reqPath);

    // HEY LOOK datascan below has its own Ncml
    // look for a dataset (non scan, non fmrc) that has an ncml element
    String ncml = datasetTracker.findNcml(DatasetPaths.canonical(reqPath));
    if (ncml != null) {
      NetcdfFile ncfile;
      if (useNetcdfJavaBuilders) {
        ncfile = NetcdfDatasets.acquireFile(new NcmlFileFactory(ncml), null, DatasetUrl.findDatasetUrl(reqPath), -1,
            null, null);
      } else {
        ncfile = NetcdfDataset.acquireFile(new NcmlFileFactory(ncml), null, DatasetUrl.findDatasetUrl(reqPath), -1,
            null, null);
      }
      if (ncfile == null)
        throw new FileNotFoundException(reqPath);
      return ncfile;
    }

    // look for a match
    DataRootMatch match = dataRootManager.findDataRootMatch(reqPath);

    // look for a feature collection dataset
    if ((match != null) && (match.dataRoot.getFeatureCollection() != null)) {
      FeatureCollectionRef featCollection = match.dataRoot.getFeatureCollection();
      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection= " + featCollection);
      InvDatasetFeatureCollection fc = featureCollectionCache.get(featCollection);
      NetcdfFile ncfile = fc.getNetcdfDataset(match.remaining);
      if (ncfile == null)
        throw new FileNotFoundException(reqPath);
      return ncfile;
    }

    // might be a pluggable DatasetSource:
    NetcdfFile ncfile = null;
    for (DatasetSource datasetSource : datasetSources) { // LOOK linear
      if (datasetSource.isMine(req)) {
        ncfile = datasetSource.getNetcdfFile(req, res);
        if (ncfile != null)
          return ncfile;
      }
    }

    // common case - its a file
    if (match != null) {
      String location = dataRootManager.getLocationFromRequestPath(reqPath);
      if (location == null)
        throw new FileNotFoundException(reqPath);

      if (hasDatasetScanNcml(match)) {
        return openNcmlDatasetScan(location, match);
      }

      DatasetUrl durl = DatasetUrl.findDatasetUrl(location);
      if (useNetcdfJavaBuilders || isLocationObjectStore(location) || location.contains("gcdm:")) {
        ncfile = NetcdfDatasets.acquireFile(durl, null);
      } else {
        ncfile = NetcdfDataset.acquireFile(durl, null);
      }
    }

    if (ncfile == null)
      throw new FileNotFoundException(reqPath);
    return ncfile;
  }

  private boolean hasDatasetScanNcml(DataRootMatch match) {
    return match != null && match.dataRoot != null && match.dataRoot.getDatasetScan() != null
        && match.dataRoot.getDatasetScan().getNcmlElement() != null;
  }

  private NetcdfFile openNcmlDatasetScan(String location, DataRootMatch match) throws IOException {
    org.jdom2.Element netcdfElem = match.dataRoot.getDatasetScan().getNcmlElement();
    // if there's an ncml element, open it through NcMLReader, supplying the underlying file
    // from NetcdfFiles.open(), therefore not being cached.
    // This is safer given all the trouble we have with ncml and caching.

    String ncmlLocation = "DatasetScan#" + location; // LOOK some descriptive name
    // open with openFile(), not acquireFile, so we skip the caches

    // look for addRecords attribute on the netcdf element. The new API in netCDF-Java does not handle this,
    // so we will handle it special here.
    Attribute addRecordsAttr = netcdfElem.getAttribute("addRecords");
    boolean addRecords = false;
    if (addRecordsAttr != null) {
      addRecords = Boolean.valueOf(addRecordsAttr.getValue());
    }

    NetcdfFile ncf;
    if (addRecords) {
      DatasetUrl datasetUrl = DatasetUrl.findDatasetUrl(location);
      // work around for presence of addRecords="true" on a netcdf element
      ncf = NetcdfDatasets.openFile(datasetUrl, -1, null, NetcdfFile.IOSP_MESSAGE_ADD_RECORD_STRUCTURE);
    } else {
      ncf = NetcdfDatasets.openFile(location, null);
    }

    NetcdfDataset.Builder<?> modifiedDsBuilder = NcmlReader.mergeNcml(ncf, netcdfElem);

    // set new location to indicate this is a dataset from a dataset scan wrapped with NcML.
    modifiedDsBuilder.setLocation(ncmlLocation);
    return modifiedDsBuilder.build();
  }

  /**
   * Open a file as a GridDataset, using getNetcdfFile(), so that it gets wrapped in NcML if needed.
   */
  // return null means request has been handled, and calling routine should exit without further processing
  public GridDataset openGridDataset(HttpServletRequest req, HttpServletResponse res, String reqPath)
      throws IOException {
    return openGridDataset(req, res, reqPath, null);
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public GridDataset openGridDataset(HttpServletRequest req, HttpServletResponse res, String reqPath,
      @Nullable StandardService service) throws IOException {
    // first look for a feature collection
    DataRootManager.DataRootMatch match = dataRootManager.findDataRootMatch(reqPath);
    if ((match != null) && (match.dataRoot.getFeatureCollection() != null)) {
      // see if its under resource control
      if (!resourceControlOk(req, res, reqPath))
        return null;

      // see if the config catalog declares this service for this collection
      checkServiceControl(service, reqPath);

      FeatureCollectionRef featCollection = match.dataRoot.getFeatureCollection();
      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection= " + featCollection);

      InvDatasetFeatureCollection fc = featureCollectionCache.get(featCollection);
      GridDataset gds = fc.getGridDataset(match.remaining);
      if (gds == null)
        throw new FileNotFoundException(reqPath);
      return gds;
    }

    // fetch it as a NetcdfFile; this deals with possible NcML
    NetcdfFile ncfile = openNetcdfFile(req, res, reqPath, service);
    if (ncfile == null)
      return null;

    NetcdfDataset ncd = null;
    try {
      // Convert to NetcdfDataset
      if (useNetcdfJavaBuilders || isLocationObjectStore(ncfile.getLocation())
          || ncfile.getLocation().contains("gcdm:")) {
        ncd = NetcdfDatasets.enhance(ncfile, NetcdfDataset.getDefaultEnhanceMode(), null);
      } else {
        ncd = NetcdfDataset.wrap(ncfile, NetcdfDataset.getDefaultEnhanceMode());
      }
      return new ucar.nc2.dt.grid.GridDataset(ncd);


    } catch (Throwable t) {
      if (ncd == null)
        ncfile.close();
      else
        ncd.close();

      if (t instanceof IOException)
        throw (IOException) t;

      String msg = ncd == null ? "Problem wrapping NetcdfFile in NetcdfDataset"
          : "Problem creating GridDataset from NetcdfDataset";
      log.error("openGridDataset(): " + msg, t);
      throw new IOException(msg + t.getMessage());
    }
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public FeatureDatasetPoint openPointDataset(HttpServletRequest req, HttpServletResponse res, String reqPath)
      throws IOException {
    return openPointDataset(req, res, reqPath, null);
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public FeatureDatasetPoint openPointDataset(HttpServletRequest req, HttpServletResponse res, String reqPath,
      @Nullable StandardService service) throws IOException {
    // first look for a feature collection
    DataRootManager.DataRootMatch match = dataRootManager.findDataRootMatch(reqPath);
    if ((match != null) && (match.dataRoot.getFeatureCollection() != null)) {
      // see if its under resource control
      if (!resourceControlOk(req, res, reqPath))
        return null;

      // see if the config catalog declares this service for this collection
      checkServiceControl(service, reqPath);

      FeatureCollectionRef featCollection = match.dataRoot.getFeatureCollection();
      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection= " + featCollection);

      InvDatasetFeatureCollection fc = featureCollectionCache.get(featCollection);
      FeatureDatasetPoint fd = fc.getPointDataset(match.remaining);
      if (fd == null)
        throw new IllegalArgumentException("Not a Point Dataset " + fc.getName());
      return fd;
    }

    // fetch it as a NetcdfFile; this deals with possible NcML
    NetcdfFile ncfile = openNetcdfFile(req, res, reqPath, service);
    if (ncfile == null)
      return null;

    Formatter errlog = new Formatter();
    NetcdfDataset ncd = null;
    try {
      if (useNetcdfJavaBuilders || isLocationObjectStore(ncfile.getLocation())) {
        ncd = NetcdfDatasets.enhance(ncfile, NetcdfDataset.getDefaultEnhanceMode(), null);
      } else {
        ncd = NetcdfDataset.wrap(ncfile, NetcdfDataset.getDefaultEnhanceMode());
      }

      final FeatureDatasetPoint featureDatasetPoint =
          (FeatureDatasetPoint) FeatureDatasetFactoryManager.wrap(FeatureType.ANY_POINT, ncd, null, errlog);

      if (featureDatasetPoint != null) {
        return featureDatasetPoint;
      } else {
        log.error("Could not open as a PointDataset: " + errlog);
        throw new UnsupportedOperationException("Could not open as a point dataset");
      }
    } catch (Throwable t) {
      if (ncd == null)
        ncfile.close();
      else
        ncd.close();

      if (t instanceof IOException)
        throw (IOException) t;

      if (t instanceof UnsupportedOperationException) {
        throw (UnsupportedOperationException) t;
      }

      String msg = ncd == null ? "Problem wrapping NetcdfFile in NetcdfDataset; "
          : "Problem calling FeatureDatasetFactoryManager; ";
      msg += errlog.toString();
      log.error("openGridDataset(): " + msg, t);
      throw new IOException(msg + t.getMessage());
    }
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public CoverageCollection openCoverageDataset(HttpServletRequest req, HttpServletResponse res, String reqPath)
      throws IOException {
    return openCoverageDataset(req, res, reqPath, null);
  }

  // return null means request has been handled, and calling routine should exit without further processing
  public CoverageCollection openCoverageDataset(HttpServletRequest req, HttpServletResponse res, String reqPath,
      @Nullable StandardService service) throws IOException {
    if (reqPath == null)
      return null;

    if (reqPath.startsWith("/"))
      reqPath = reqPath.substring(1);

    // see if its under resource control
    if (!resourceControlOk(req, res, reqPath))
      return null;

    // see if the config catalog declares this service for this dataset
    checkServiceControl(service, reqPath);

    // if ncml, must handle specially.
    // check this before checking for a datasetRoot or featureCollection,
    // since the urlPath doesn't need to point to a file if there is ncml
    String ncml = datasetTracker.findNcml(DatasetPaths.canonical(reqPath));
    if (ncml != null) {
      Optional<FeatureDatasetCoverage> opt =
          CoverageDatasetFactory.openNcmlString(ncml, DatasetUrl.findDatasetUrl(reqPath).getTrueurl());
      if (!opt.isPresent())
        throw new FileNotFoundException("NcML is not a Grid Dataset " + reqPath + " err=" + opt.getErrorMessage());

      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection from NcML");
      return opt.get().getSingleCoverageCollection();
    }

    // then look for a feature collection
    DataRootManager.DataRootMatch match = dataRootManager.findDataRootMatch(reqPath);
    if ((match != null) && (match.dataRoot.getFeatureCollection() != null)) {
      FeatureCollectionRef featCollection = match.dataRoot.getFeatureCollection();
      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection= " + featCollection);

      InvDatasetFeatureCollection fc = featureCollectionCache.get(featCollection);
      CoverageCollection gds = fc.getGridCoverage(match.remaining);
      if (gds == null)
        throw new FileNotFoundException(reqPath);
      return gds;
    }

    // otherwise, assume it's a local file with a datasetRoot in the urlPath.
    String location = getLocationFromRequestPath(reqPath);

    // Ncml in datasetScan
    if (location != null && hasDatasetScanNcml(match)) {
      return openCoverageFromDatasetScanNcml(location, match, reqPath);
    }

    // try to open as a FeatureDatasetCoverage. This allows GRIB to be handled specially
    if (location != null) {
      Optional<FeatureDatasetCoverage> opt = CoverageDatasetFactory.openCoverageDataset(location);
      // hack - CoverageDatasetFactory bombs out on an object store location string during the grib check,
      // this is the code from CoverageDatasetFactory.openCoverageDataset that comes after the grib check.
      if (!opt.isPresent() && isLocationObjectStore(location) || location.contains("gcdm:")) {
        // hack 2 - DtCoverageDataset not ported, so need to open the NetcdfDataset object through NetcdfDatasets
        // and pass that to CoverageDataset
        DtCoverageDataset gds = new DtCoverageDataset(NetcdfDatasets.openDataset(location));
        if (!gds.getGrids().isEmpty()) {
          FeatureDatasetCoverage result = DtCoverageAdapter.factory(gds, new Formatter());
          opt = Optional.of(result);
        }
      }

      if (!opt.isPresent())
        throw new FileNotFoundException("Error opening grid dataset " + reqPath + ". err=" + opt.getErrorMessage());

      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection from file= " + location);
      return opt.get().getSingleCoverageCollection(); // LOOK doesnt have to be single, then what is the URL?
    }

    return null;
  }

  private CoverageCollection openCoverageFromDatasetScanNcml(String location, DataRootMatch match, String reqPath)
      throws IOException {
    final NetcdfFile ncf = openNcmlDatasetScan(location, match);
    final NetcdfDataset ncd = NetcdfDatasets.enhance(ncf, NetcdfDataset.getDefaultEnhanceMode(), null);
    final DtCoverageDataset gds = new DtCoverageDataset(ncd);

    if (gds.getGrids().isEmpty()) {
      throw new FileNotFoundException("Error opening grid dataset " + reqPath + ". err= no grids found.");
    }

    final FeatureDatasetCoverage coverage = DtCoverageAdapter.factory(gds, new Formatter());
    return coverage.getSingleCoverageCollection();
  }

  public SimpleGeometryFeatureDataset openSimpleGeometryDataset(HttpServletRequest req, HttpServletResponse res,
      String reqPath) throws IOException {
    return openSimpleGeometryDataset(req, res, reqPath, null);
  }

  public SimpleGeometryFeatureDataset openSimpleGeometryDataset(HttpServletRequest req, HttpServletResponse res,
      String reqPath, @Nullable StandardService service) throws IOException {
    // first look for a feature collection
    DataRootManager.DataRootMatch match = dataRootManager.findDataRootMatch(reqPath);
    if ((match != null) && (match.dataRoot.getFeatureCollection() != null)) {
      // see if its under resource control
      if (!resourceControlOk(req, res, reqPath))
        return null;

      // see if the config catalog declares this service for this collection
      checkServiceControl(service, reqPath);

      FeatureCollectionRef featCollection = match.dataRoot.getFeatureCollection();
      if (log.isDebugEnabled())
        log.debug("  -- DatasetHandler found FeatureCollection= " + featCollection);

      InvDatasetFeatureCollection fc = featureCollectionCache.get(featCollection);
      SimpleGeometryFeatureDataset fd = fc.getSimpleGeometryDataset(match.remaining);
      if (fd == null)
        throw new IllegalArgumentException("Not a Simple Geometry Dataset " + fc.getName());
      return fd;
    }

    // fetch it as a NetcdfFile; this deals with possible NcML
    NetcdfFile ncfile = openNetcdfFile(req, res, reqPath, service);
    if (ncfile == null)
      return null;

    Formatter errlog = new Formatter();
    NetcdfDataset ncd = null;
    try {
      if (useNetcdfJavaBuilders || isLocationObjectStore(ncfile.getLocation())) {
        ncd = NetcdfDatasets.enhance(ncfile, NetcdfDataset.getDefaultEnhanceMode(), null);
      } else {
        ncd = NetcdfDataset.wrap(ncfile, NetcdfDataset.getDefaultEnhanceMode());
      }
      return (SimpleGeometryFeatureDataset) FeatureDatasetFactoryManager.wrap(FeatureType.SIMPLE_GEOMETRY, ncd, null,
          errlog);

    } catch (Throwable t) {
      if (ncd == null)
        ncfile.close();
      else
        ncd.close();

      if (t instanceof IOException)
        throw (IOException) t;

      String msg = ncd == null ? "Problem wrapping NetcdfFile in NetcdfDataset; "
          : "Problem calling FeatureDatasetFactoryManager; ";
      msg += errlog.toString();
      log.error("openSimpleGeometryDataset(): " + msg, t);
      throw new IOException(msg + t.getMessage());
    }
  }
  /////////////////////////////////////////////////////////////////
  // Resource control

  /**
   * Check if this is making a request for a restricted dataset, and if so, if its allowed.
   *
   * @param req the request
   * @param res the response
   * @param reqPath the request path; if null, use req.getPathInfo()
   * @return true if ok to proceed. If false, the appropriate error or redirect message has been sent, the caller only
   *         needs to return.
   */
  public boolean resourceControlOk(HttpServletRequest req, HttpServletResponse res, String reqPath) {
    if (null == reqPath)
      reqPath = TdsPathUtils.extractPath(req, null);

    // A dataset is identified by its canonical path. A request spelled differently (e.g. with a trailing or doubled
    // slash) opens the same file, so it must be held to the same restriction.
    final String datasetPath;
    try {
      datasetPath = DatasetPaths.canonical(reqPath);
    } catch (IllegalArgumentException e) {
      log.debug("resourceControlOk: rejecting request path {}: {}", reqPath, e.getMessage());
      sendBadRequest(res, e.getMessage());
      return false;
    }

    return resourceAuthorized(req, res, requiredRoles(reqPath, datasetPath));
  }

  /**
   * Every restriction that applies to a request path, in the order they are checked:
   * <ol>
   * <li>the restriction of the data root the canonical path is under (datasetScan, featureCollection);</li>
   * <li>the restriction of the config catalog dataset with this path;</li>
   * <li>for a non-canonical spelling that resolves under a different data root, that root's restriction.</li>
   * </ol>
   * A request must satisfy all of them.
   *
   * @param reqPath the request path, as requested
   * @param datasetPath its canonical form
   * @return the distinct roles; empty if the path is not restricted
   */
  private Set<String> requiredRoles(String reqPath, String datasetPath) {
    Set<String> roles = new LinkedHashSet<>();
    DataRootManager.DataRootMatch match = dataRootManager.findDataRootMatch(datasetPath);
    if (match != null)
      addRole(roles, match.dataRoot.getRestrict()); // datasetScan, featCollection are restricted at the dataRoot
    addRole(roles, datasetTracker.findResourceControl(datasetPath)); // regular datasets tracked here

    // The file is resolved from the path as requested, and data roots are matched by prefix, so a non-canonical
    // spelling can resolve under a different data root than the canonical path does. Hold it to that root too.
    if (isNonCanonical(reqPath, datasetPath)) {
      DataRootManager.DataRootMatch requestedMatch = dataRootManager.findDataRootMatch(reqPath);
      if (requestedMatch != null && (match == null || !requestedMatch.rootPath.equals(match.rootPath)))
        addRole(roles, requestedMatch.dataRoot.getRestrict());
    }
    return roles;
  }

  private static void addRole(Set<String> roles, @Nullable String role) {
    if (role != null)
      roles.add(role);
  }

  /**
   * Does the request path differ from its canonical form, other than by the single leading slash that the data root
   * lookup ignores?
   */
  private static boolean isNonCanonical(String reqPath, String datasetPath) {
    String path = reqPath.startsWith("/") ? reqPath.substring(1) : reqPath;
    return !path.equals(datasetPath);
  }

  private static void sendBadRequest(HttpServletResponse res, String message) {
    try {
      res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid dataset path: " + message);
    } catch (IOException ioe) {
      log.warn("Could not send bad request response", ioe);
    }
  }

  /////////////////////////////////////////////////////////////////
  // Per-dataset service control

  /**
   * Is this service declared in the config catalog for the dataset at this path?
   * <br>
   * This is in addition to the global service control of {@link AllowedServices}, and can only narrow it.
   * A path with no recorded service set is allowed, so that missing data never causes a blanket denial.
   * <br>
   * 
   * @param service the service being requested; null means do not check
   * @param reqPath the request path
   * @return true if ok to proceed
   */
  public boolean serviceControlOk(@Nullable StandardService service, String reqPath) {
    if (service == null || reqPath == null)
      return true;
    if (allowedServices != null && !allowedServices.isAllowOnlyDeclared())
      return true; // enforcement turned off server wide

    // the dataset is identified by its canonical path, as in resourceControlOk
    final String datasetPath;
    try {
      datasetPath = DatasetPaths.canonical(reqPath);
    } catch (IllegalArgumentException e) {
      return false; // no dataset has this path
    }

    // An individually declared dataset is an exact path match, so it wins over a prefix-matched dataRoot;
    // A dataset's urlPath may start with the path of a datasetScan or featureCollection it is not part of
    Set<ServiceType> declared = (datasetTracker == null) ? null : datasetTracker.findAllowedServices(datasetPath);
    if (declared == null) {
      // datasetScan and featureCollection may declare their services at the dataRoot
      declared = dataRootManager.findDeclaredServices(datasetPath);
    }

    // nothing recorded for this path; fail open
    if (declared != null && !declared.contains(service.getType()))
      return false;

    // a non-canonical spelling may resolve under a different data root; hold it to that root's services too
    if (isNonCanonical(reqPath, datasetPath)) {
      Set<ServiceType> requestedDeclared = dataRootManager.findDeclaredServices(reqPath);
      if (requestedDeclared != null && !requestedDeclared.contains(service.getType()))
        return false;
    }

    return true;
  }

  /**
   * Throw {@link ServiceNotAllowed} if this service is not declared for the dataset at this path.
   * <br>
   * 
   * @param service the service being requested; null means do not check
   * @param reqPath the request path
   */
  public void checkServiceControl(@Nullable StandardService service, String reqPath) {
    if (serviceControlOk(service, reqPath))
      return;
    // will be logged and handled by thredds.server.TdsErrorHandling
    throw new ServiceNotAllowed(service.getType() + " not enabled for dataset " + reqPath);
  }

  // Is the request authorized for every one of these roles? If not, the Authorizer has sent the appropriate error
  // or redirect.
  private boolean resourceAuthorized(HttpServletRequest req, HttpServletResponse res, Set<String> roles) {
    if (roles.isEmpty())
      return true;
    if (debugResourceControl)
      System.out.println("DatasetHandler request has resource control =" + roles + "\n"
          + ServletUtil.showRequestHeaders(req) + ServletUtil.showSecurity(req, String.join(",", roles)));

    // A request from a network the administrator trusts for every one of these roles skips the Authorizer, whatever
    // it is. Off unless configured in threddsConfig.xml; see TrustedNetworks. All roles are known here, so a request
    // is recorded as let through only when nothing is left to check.
    TrustedNetworks.Decision decision = trustedNetworks.check(req, roles);
    trustedNetworks.record(req, res, decision);
    if (decision.isPermitted())
      return true;

    for (String role : roles) {
      try {
        if (!restrictedDatasetAuthorizer.authorize(req, res, role))
          return false;
      } catch (Exception e) {
        throw new RuntimeException(e.getMessage());
      }
    }

    if (debugResourceControl)
      System.out.println("ResourceControl granted = " + roles);

    return true;
  }


  /////////////////////////////////////////////////////////
  // DatasetSource

  public void registerDatasetSource(String className) {
    Class vClass;
    try {
      vClass = DatasetManager.class.getClassLoader().loadClass(className);
    } catch (ClassNotFoundException e) {
      log.error("Attempt to load DatasetSource class " + className + " not found");
      return;
    }

    if (!(DatasetSource.class.isAssignableFrom(vClass))) {
      log.error("Attempt to load class " + className + " does not implement " + DatasetSource.class.getName());
      return;
    }

    // create instance of the class
    Object instance;
    try {
      instance = vClass.newInstance();
    } catch (InstantiationException e) {
      log.error(
          "Attempt to load Viewer class " + className + " cannot instantiate, probably need default Constructor.");
      return;
    } catch (IllegalAccessException e) {
      log.error("Attempt to load Viewer class " + className + " is not accessible.");
      return;
    }

    registerDatasetSource((DatasetSource) instance);
  }

  public void registerDatasetSource(DatasetSource v) {
    datasetSources.add(v);
  }

  ///////////////////////////////////////////////////////////////////////////////////////////////
  // debugging
  public InvDatasetFeatureCollection openFeatureCollection(FeatureCollectionRef ftCollection) throws IOException {
    return featureCollectionCache.get(ftCollection);
  }

  void makeDebugActions() {
    DebugCommands.Category debugHandler = debugCommands.findCategory("Catalogs");
    DebugCommands.Action act;

    act = new DebugCommands.Action("showDatasetTrackerDB", "Show DatasetTracker database") {
      public void doAction(DebugCommands.Event e) {
        Formatter f = new Formatter();
        datasetTracker.showDB(f);
        e.pw.println(Escape.html(f.toString()));
      }
    };
    debugHandler.addAction(act);

  }

}
