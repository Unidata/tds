---
title: Restrict Access To The TDS
last_updated: 2026-12-29
sidebar: admin_sidebar
toc: true
permalink: restrict_access_to_tds.html
---

## Methods Of Restricting Access

There are three options to limit access to specific datasets or the TDS application as a whole:

* [Limit Access To Entire TDS By IP/Host](#limit-access-to-entire-tds-by-iphost)
* [Limit Access To Parts Or Entire TDS By User/Role](#limit-access-to-parts-or-entire-tds-by-userrole)
* [Limit Access To Specific Dataset By User/Role](#limit-access-to-specific-dataset-by-userrole)

They can be used individually or in combination with one another.

An administrator can also [allow trusted networks to access restricted datasets](#allow-trusted-networks-to-access-restricted-datasets) without a login.
This is an exception to the third option, not another way to restrict access.
All of these options rely upon the Tomcat servlet container functionality to a certain degree.

## Limit Access To Entire TDS By IP/Host

The Tomcat `RemoteHostValve` or `RemoteAddrValve` allows you to either allow or deny access to the TDS (or other web applications) by IP address or host name.  This is an _application-wide_ approach to access control.

Configure the valves in the Tomcat `${tomcat_home}/conf/server.xml` or web application `META-INF/context.xml` files.

{%include note.html content="
These valves rely on incoming IP addresses or hostnames which are vulnerable to spoofing. 
Also, this approach is not much help when dealing with [DHCP](https://en.wikipedia.org/wiki/Dynamic_Host_Configuration_Protocol){:target='_blank'} clients.


Behind a reverse proxy, these valves see the proxy's address for every request unless Tomcat's `RemoteIpValve` is configured. See [Passing The Client Address To The TDS](tds_behind_proxy.html#passing-the-client-address-to-the-tds).
" %} 

### `RemoteAddrValve`

The `RemoteAddrValve` compares the client IP address against one or more regular expressions to either allow or refuse the request from this client.

#### Example `RemoteAddrValve` Use

1. Using the `RemoteAddrValve` to allow access only for the clients connecting from localhost:

   ~~~xml
   <!-- This example only allows access from localhost -->
   <Valve className="org.apache.catalina.valves.RemoteAddrValve"
          allow="127\.\d+\.\d+\.\d+|::1|0:0:0:0:0:0:0:1"/>
   ~~~
   
2. Using the `RemoteAddrValve` to allow unrestricted access for the clients connecting from localhost but for all other clients only to port 8443:
   ~~~xml
   <!-- This example allows 8080 access from localhost but all other connections must use 8443  -->
   <Valve className="org.apache.catalina.valves.RemoteAddrValve"
          addConnectorPort="true"
          allow="127\.\d+\.\d+\.\d+;\d*|::1;\d*|0:0:0:0:0:0:0:1;\d*|.*;8443"/>
   ~~~

### `RemoteHostValve`

The `RemoteHostValve` compares the client hostname against one or more regular expressions to either allow or refuse the request from this client.

#### Example `RemoteHostValve` Use

1. Using the `RemoteHostValve` to restrict access based on resolved host names:

   ~~~xml
   <!-- This example denies access based on host names -->
   <Valve className="org.apache.catalina.valves.RemoteHostValve"
              deny=".*\.bandwidthhogs\.com" />
   ~~~  

   {% capture remote_host_valve %}
      Consult the Tomcat [Remote Host Valve](https://tomcat.apache.org/tomcat-{{ site.tomcat_version }}-doc/config/valve.html#Remote_Host_Valve){:target='_blank'}  documentation for more information about valve syntax and options.
   {% endcapture %}
   {% include info.html content=remote_host_valve%}


## Limit Access To Parts Or Entire TDS By User/Role

Use a web application's [deployment descriptor](https://docs.oracle.com/cd/E19316-01/819-3669/6n5sg7bhc){:target="_blank"} (`web.xml`) file to limit access to parts or all of the application.

Servlet containers, including Tomcat, can implement access control configurations found in the deployment descriptor file by enforcing user authentication to the restricted resources.
This type of access control works well when you want to restrict your entire site to a single set of users, or when you want to give access to different datasets to different users. 

{%include note.html content="
You will need to configure the [user authentication credentials](/digested_passwords.html) in Tomcat to and should enable [TLS/SSL encryption](/enable_tls_encryption.html) to utilize this type of access control.
" %}

### Creating A `security-constraint` In `web.xml`

Restrict a pattern of URLs, by adding `<security-constraint>` elements into the deployment descriptor (`web.xml`) file. 
The following fragment will force **all** URL accesses that have the `urlPattern` to authorized users with the role `roleName`. 
The `<transport-guarantee>` elements forces a switch to communication over the TLS/SSL socket:

~~~xml
<security-constraint>
  <web-resource-collection>
    <web-resource-name>restrict by URL</web-resource-name>
    <url-pattern>urlPattern</url-pattern>
    <http-method>GET</http-method>
  </web-resource-collection>
  <auth-constraint>
    <role-name>roleName</role-name>
  </auth-constraint>
  <user-data-constraint>
    <transport-guarantee>CONFIDENTIAL</transport-guarantee>
  </user-data-constraint>
</security-constraint>
~~~

#### Example `<security-constraint>` Use

~~~xml
<security-constraint>
  <web-resource-collection>
    <web-resource-name>restrict by URL</web-resource-name>
    <url-pattern>/dodsC/dataRoot/*</url-pattern>
    <http-method>GET</http-method>
  </web-resource-collection>
  <auth-constraint>
    <role-name>tiggeRole</role-name>
  </auth-constraint>
  <user-data-constraint>
    <transport-guarantee>CONFIDENTIAL</transport-guarantee>
  </user-data-constraint>
</security-constraint>
~~~

You do **not** include `/thredds` in the `<url-pattern>` element. 
Also, if you are using multiple data services, you must include each service's URL pattern.

#### Example `<url-pattern>` Use

~~~xml
<web-resource-collection>
  <web-resource-name>restrict by URL</web-resource-name>
  <url-pattern>/dodsC/testEnhanced/*</url-pattern>
  <url-pattern>/fileServer/testEnhanced/*</url-pattern>
  <http-method>GET</http-method>
</web-resource-collection>
~~~

{%include info.html content="
Consult the [Using Deployment Descriptors to Secure Web Applications](https://docs.oracle.com/cd/E19226-01/820-7627/6nisfjn8c/){:target='_blank'} by Oracle for the documentation outlining the role of the deployment descriptor in web application security.
" %}

## Limit Access To Specific Dataset By User/Role

THREDDS catalogs offer a more fine-grained approach to access control of datasets.

### How It Works

A more fine-grained approach is to modify the `dataset` elements in the [TDS configuration catalog](server_side_catalog_specification.html). 
To do this, you add an attribute on a `dataset` or `datasetScan` element in the TDS catalog: `restrictAccess="roleName"`. 
All services that use that dataset will be restricted to users with the named role.

If a dataset has its own `restrictAccess` and is also inside a `datasetScan` or `featureCollection` with a different `restrictAccess`, both apply: a user needs both roles.
    
When a client tries to access a restricted dataset, it is redirected to a URL that triggers a security challenge. 
If the challenge is successful, the client is redirected back to the original dataset URL, except now it has an authenticated session, represented by a session cookie passed to the client. 
For subsequent requests by the same client, no authentication is needed as long as the session remains valid.

The default TDS configuration uses BASIC authentication [digested passwords](/digested_passwords.html). 
By modifying the TDS deployment descriptor (`web.xml`) file, the server administrator can require that authentication be done differently, (e.g., require TLS/SSL). 
You can also plug in your own Authentication.

{%include warning.html content="
Changes to the TDS `web.xml` must be **manually** propagated to new versions of the TDS when upgrading.
" %} 

### Client Communication With The TDS

To access any restricted dataset that a TDS might serve, a client such as a browser, OPeNDAP enabled application, or WCS client, must be able to:

1 Follow redirects, including circular redirects;
2 Switch to TLS/SSL and back;
3 Perform Basic and Digest authentication;
4 Answer the security challenges with the appropriate user name and password; and
5 Return session cookies.

Clients on a [trusted network](#allow-trusted-networks-to-access-restricted-datasets) need none of these for datasets of the roles their network is trusted for.

#### How To Configure Restricted Datasets

1.  Decide on distinct sets of datasets that need to be restricted. 
For each set, choose a name called a `security role`. 
Avoid special characters in the role names, especially `/"><'` and space. 

    For example, suppose you have three sets of restricted data that you call `ccsmData`, `fieldProject`, `tiggeData`.

2.  Add each role to the `${tomcat_home}/conf/tomcat-users.xml` file, along with the `restrictedDatasetUser` role:

    ~~~xml
    <role rolename="restrictedDatasetUser"/>
    <role rolename="ccsmData"/>
    <role rolename="fieldProject"/>
    <role rolename="tiggeData"/>
    ~~~

    If you only have one set of datasets that you want to restrict, you can use just the `restrictedDatasetUser`, i.e., you don't need to have multiple roles. 
    However, you **must always** use the name `restrictedDatasetUser`.

3.  [Add each user](/digested_passwords.html) who should have authorization to the `tomcat-users.xml` file. 
A user may have multiple roles, and must always have the `restrictedDatasetUser` role:

    ~~~xml
    <user username="john" 
          password="df693bv78sdcf8da45980f340923789093fc1585808170b2027677195e0ad121f87b27320ae$1$55003acb56e907b1wo95jflw8459475035gj0s8304g66fhs7fnns" 
          roles="ccsmData,restrictedDatasetUser"/>
    <user username="tiggeUser" 
          password="bb7a2b6cf8da7122125c663fc1585808170b2027677195e0ad121f87b27320ae$1$55003acb56e907b19d29d3b4211dc98c837354690bc90579742d6747efeec4ea" 
          roles="tiggeData,restrictedDatasetUser"/>
    <user username="luci" 
          password="fjs7eglls8976497044f575fh6870884830f6980362535e5fg789046254867hj$1$88906khl56e980b19dfh749607388gh64807dc98c783636hj8654859hgkgj8fnd" 
          roles="fieldProject,tiggeData,restrictedDatasetUser"/>
    ~~~
    {%include warning.html content="
    Make sure *none* of these `restrictedDatasetUsers` have any of the \"secure\" roles such as `tdsConfig`, `manager`, or `admin`.
    
     
    The `tdsConfig`, `manager` and `admin` roles allow access to secure parts of Tomcat and TDS. 
    These can only be accessed using HTTPS (TLS), and thus are considered secure. 
    
    
    If you are restricting access to datasets, you will also add other users who will have the `restrictedDatasetUser` role. 
    The `restrictedDatasetUser` usage can also use non-HTTPS URLs, and so is vulnerable to [session hijacking](enable_tls_encryption.html). 
    
    
    By keeping the roles separate, you make sure the worst that can happen is that someone can download some scientific data they shouldn't have access to.
    " %} 
    
4.  In the [TDS configuration catalogs](/server_side_catalog_specification.html), add `restrictAccess={security role}` attributes to the `dataset` or `datasetScan` elements. 
This will also restrict access to all children of those datasets. 

    #### Example `restrictAccess={security role}` Use

    ~~~xml
    <?xml version="1.0" encoding="UTF-8"?>
    <catalog name="TDS Catalog" xmlns="http://www.unidata.ucar.edu/namespaces/thredds/InvCatalog/v1.0">
      <service name="thisDODS" serviceType="OpenDAP" base="/thredds/dodsC/" />
      <datasetRoot path="test" location="/data/testdata/"/>
      <dataset name="Test Single Dataset" ID="testDataset" serviceName="thisDODS"
          urlPath="test/testData.nc" restrictAccess="tiggeData">
        <dataset name="Nested" ID="nested" serviceName="thisDODS" urlPath="test/nested/testData.nc" />
      </dataset>
      <datasetScan name="Test all files in a directory" ID="testDatasetScan"
          path="testAll" location="/data/testdata" restrictAccess="ccsmData">
        <metadata inherited="true">
          <serviceName>thisDODS</serviceName>
        </metadata>
      </datasetScan>
    </catalog>
    ~~~

    The `dataset` with `ID` `testDataset`, as well as its child dataset nested are restricted, as are all the datasets generated by the `datasetScan`. 
    Users can see these datasets in the catalogs, but when they try to access the data, they will be challenged to authenticate.

5.  After restarting Tomcat, use a browser to navigate to a restricted dataset. 
You should be prompted for a username and password. This must match a user that has a `role` matching the `restrictAccess` attribute on the dataset.

    {%include troubleshooting.html content="
     In the BASIC and DIGEST authentication processes, your browser will send _cached_ credentials, if they exist, to the server without giving you a chance to re-enter. 
     
     
     You will need to clear your browser cache of incorrect or out-of-date credentials in order to authenticate successfully. 
     Depending on your browser, this may require exiting all instances of the browser and restarting it.
     
     
     Furthermore, make sure your user has the `restrictedDatasetUser` security role in addition to the role needed to access the desired dataset.
     " %} 

## Allow Trusted Networks To Access Restricted Datasets

The TDS can let requests from networks you trust skip the login for [restricted datasets](#limit-access-to-specific-dataset-by-userrole).
You list the networks in CIDR notation in `threddsConfig.xml`, each one for one or more roles used in `restrictAccess` attributes.
A request from a listed network, for a dataset restricted to one of that network's roles, is served without authentication.
Requests from anywhere else, and requests for datasets restricted to other roles, need a login as usual.
When more than one role applies to a dataset, the network must be trusted for each of them.
Requests from web browsers always need a login, as explained in [Requests From Web Browsers](#requests-from-web-browsers).

This feature is off unless you configure it.
It does **not**:

* satisfy a `<security-constraint>` in `web.xml`, so it never opens the admin and debug pages, or other paths protected by Tomcat;
* change which services are enabled, server-wide or for a dataset;
* change what the catalogs show: restricted datasets are listed either way.

### When To Use Trusted Networks

Use trusted networks for machines that you control, or whose addresses will not change hands, and that need restricted data without a user account.
It is meant for programs, such as netCDF-Java, Python scripts or `curl`, not for people using a web browser.
For example:

* a compute cluster or data processing servers on your internal network;
* a partner's server with a fixed public address.

Do not use trusted networks in place of user accounts for people on shared or public networks.
Everyone whose traffic comes from a listed address gets in, and the TDS cannot tell them apart.

### Before You Enable Trusted Networks

{%include warning.html content="
The TDS decides whether a request comes from a trusted network by the address of the machine that connected to Tomcat.
If the TDS runs behind a reverse proxy or a load balancer, that machine is the proxy, for **every** request.
Listing the proxy's address, or a range that contains it, would let anyone who can reach the proxy skip the login.

If you use a proxy, first [configure Tomcat's `RemoteIpValve`](tds_behind_proxy.html#passing-the-client-address-to-the-tds) so that Tomcat sees the address of the real client.
The TDS never reads `X-Forwarded-For` or similar headers itself.
" %}

### Configuring Trusted Networks

Add a `RestrictedAccess` element to `${tds.content.root.path}/thredds/threddsConfig.xml`:

~~~xml
<RestrictedAccess>
  <trustedNetworks>
    <network cidr="10.20.0.0/16" role="metarDatasets"/>
    <network cidr="2001:db8:42::/48" role="metarDatasets"/>
    <network cidr="192.0.2.7/32">
      <role>metarDatasets</role>
      <role>fieldProject</role>
    </network>
  </trustedNetworks>
</RestrictedAccess>
~~~

Each `network` element lists one range, in its `cidr` attribute, and the roles it is trusted for:

* Give one role in the `role` attribute, or several roles, each in a `role` element, but not both.
* Each role must match a `restrictAccess` value exactly, including upper and lower case.
  There is no wildcard: a network opens only the datasets of its own roles.
* A network with several roles is trusted for each of them: for datasets restricted to any one of them, and for datasets that need more than one of them.
* The `role` attribute is always one role, even if it contains a comma, so that role names with commas (such as LDAP distinguished names) work.
  The TDS warns about a comma there, since it is usually meant as a list: list several roles in `role` elements instead.
* The range must be in CIDR notation: an IP address, a `/`, and a prefix length.
  Host names are not allowed.
* The address must be the first address of the range.
  For example, `10.20.0.0/16` is accepted, but `10.20.1.0/16` is refused.
* IPv4 and IPv6 are both supported.
  A client with both kinds of address may connect with either one, so list both.
* The shortest prefix allowed is `/8` for IPv4 and `/48` for IPv6.
  To trust more addresses, list several ranges.
* Keep ranges as small as you can.
  A single host is `/32` for IPv4 and `/128` for IPv6.

Element names are case-sensitive.
There must be only one `RestrictedAccess` element, holding one `trustedNetworks` element, and nothing else may appear inside either of them, except a `file` attribute on `trustedNetworks` (see [Keeping Trusted Networks In A Separate File](#keeping-trusted-networks-in-a-separate-file)).

If a dataset has its own `restrictAccess` inside a `datasetScan` or `featureCollection` with a different one, a request needs both roles.
To let it through without a login, list the network for both roles.

The TDS reads the configuration when it starts.
After a change, restart Tomcat or [reload the trusted networks](#reloading-trusted-networks).

The TDS checks the configuration when it starts or reloads it, and logs what is wrong:

* **An invalid `network` entry is skipped.**
  This covers a bad or missing range, a missing or empty role, a role given both as an attribute and as elements, and an unexpected attribute, element or text in the entry.
  A range written as the text of the element, `<network role="metarDatasets">10.20.0.0/16</network>`, is an invalid entry too: put it in the `cidr` attribute.
  The TDS leaves out the whole entry and logs an error for it, and the valid entries still apply.
  Clients covered only by a skipped entry need a login until you fix it.
* **A problem with the structure turns the whole feature off.**
  This covers a repeated `RestrictedAccess` or `trustedNetworks` element, a name in the wrong case, and anything else inside either element, such as an option this version of the TDS doesn't know.
  It also covers a [file of networks](#keeping-trusted-networks-in-a-separate-file) that is missing or can't be used.
  The TDS can't tell which entries you meant, so requests from every network need a login until you fix it.

### Keeping Trusted Networks In A Separate File

If `threddsConfig.xml` is kept in a public repository, you can keep the networks out of it.
Name a file of networks in the `file` attribute of `trustedNetworks`, and leave the element empty:

~~~xml
<RestrictedAccess>
  <trustedNetworks file="trustedNetworksConfig.xml"/>
</RestrictedAccess>
~~~

The file holds a `trustedNetworks` element with the `network` entries, written as above:

~~~xml
<?xml version="1.0" encoding="UTF-8"?>
<trustedNetworks>
  <network cidr="10.20.0.0/16" role="metarDatasets"/>
  <network cidr="2001:db8:42::/48" role="metarDatasets"/>
</trustedNetworks>
~~~

* A relative path is resolved against `${tds.content.root.path}/thredds/`.
  An absolute path can point anywhere, for example to `/etc/thredds/`, or to a secret mounted into a container.
* The same rules apply to the entries in the file, and messages about them name the file.
* List the networks either in the file or in `threddsConfig.xml`, not both.
* The file can't be in `${tds.content.root.path}/thredds/public/`, which the TDS serves to anyone without a login.
  It can't contain a `DOCTYPE`, and it can't name another file.
* If the file is missing or can't be read, the whole feature is off.
  For example, this happens if you deploy from the public repository and forget to add the file.
* The TDS warns if the file can be written by its group or by all users, since anyone who can write it can trust a network.

Keep the file out of the public repository: put it outside the repository, or add it to `.gitignore`.
Track changes to it somewhere private, since the public history no longer shows who trusted which network.

Keeping the networks private hides your network layout, but it isn't what protects the data: a client must still send its requests from a trusted address.
The public `threddsConfig.xml` still shows that trusted networks are in use, just as the `restrictAccess` roles in your catalogs do.

### Checking Trusted Networks

After restarting Tomcat, look in `${tds.content.root.path}/thredds/logs/serverStartup.log`.
After a [reload](#reloading-trusted-networks), the same lines are in the response.
When the configuration is valid, there is one line for each role:

~~~
TrustedNetworks ENABLED: role=metarDatasets ranges=[10.20.0.0/16, 2001:db8:42::/48]
~~~

When the networks are in a file of their own, a line before these names it: `TrustedNetworks: networks read from` and the path.

For each skipped entry there is an `ERROR` line that starts `TrustedNetworks: skipping invalid entry` and says what is wrong.
After the `ENABLED` lines, a warning that starts `TrustedNetworks ENABLED with` says how many entries were skipped.

When the whole feature is off, there are one or more `ERROR` lines, ending with one that starts `TrustedNetworks DISABLED`.
If there is neither, the TDS did not find the `RestrictedAccess` element at all: check its spelling, including upper and lower case.
The TDS also logs a warning for each range that is often shared by many users, such as loopback, link-local and carrier-grade NAT addresses.

Then request a restricted file from a trusted machine, and from a machine that is not trusted.
Use `curl` or another program, not a web browser: a browser is asked to log in even on a trusted machine.

~~~bash
# from a trusted machine: expect 200
$ curl -s -o /dev/null -w '%{http_code}\n' https://tds.example.edu/thredds/fileServer/<restricted dataset path>
# from any other machine: expect 307, a redirect to /thredds/restrictedAccess/<role>
$ curl -s -o /dev/null -w '%{http_code}\n' https://tds.example.edu/thredds/fileServer/<restricted dataset path>
~~~

### Reloading Trusted Networks

To apply a change to the trusted networks without restarting Tomcat, edit `threddsConfig.xml` or the file of networks, then send a `POST` request to `/thredds/admin/trustedNetworks/reload`:

~~~bash
$ curl -u <admin user> -X POST https://tds.example.edu/thredds/admin/trustedNetworks/reload
~~~

Like the other [remote management](remote_management_ref.html) pages, this needs a user with the `tdsConfig` role, over HTTPS.
The TDS reads the `RestrictedAccess` element from `threddsConfig.xml` again, and the file of networks it names, if any, with the same rules as at startup.
The request itself holds no settings, and no other setting in the file is reloaded: those still need a restart.

The response starts with `TrustedNetworks ENABLED` or `TrustedNetworks DISABLED`.
It then lists the messages a restart would log in `serverStartup.log`, each starting with its level, and then what changed for each role:

~~~
TrustedNetworks ENABLED
INFO TrustedNetworks ENABLED: role=metarDatasets ranges=[10.20.0.0/16, 2001:db8:42::/48]
INFO TrustedNetworks: requests from these networks skip authentication for datasets with the matching restrictAccess role. Requests from web browsers are not let through. Behind a reverse proxy, configure Tomcat's RemoteIpValve first. See https://docs.unidata.ucar.edu/tds/current/adminguide/restrict_access_to_tds.html#allow-trusted-networks-to-access-restricted-datasets
Changes:
  role=metarDatasets added=[2001:db8:42::/48] removed=[10.30.0.0/16]
~~~

When nothing changed, `Changes:` is followed by `none`.
The new configuration applies from the next request; a download already under way finishes.

A reload that finds a problem has the same effect a restart would.
An invalid entry is skipped.
A problem with the structure, or a `threddsConfig.xml` that is missing or is not well-formed XML, turns the whole feature off until you fix it and reload again.
So check the first line of the response, and look for `ERROR` lines.

The messages are also logged in `threddsServlet.log`.
Each reload is logged in `restrictedAccessBypass.log`, with who asked for it and what changed:

~~~
2026-12-29T14:22:11.587 -0700 [      28] configuration reloaded (user=admin remote=10.20.3.4): ENABLED
2026-12-29T14:22:11.587 -0700 [      28] configuration change: role=metarDatasets added=[2001:db8:42::/48] removed=[10.30.0.0/16]
~~~

### Requests From Web Browsers

A request from a web browser always gets the normal login, even from a trusted network.
The TDS recognizes a browser by the `Sec-Fetch-*` and `Origin` headers that browsers add to their requests.
Programs such as netCDF-Java, Python and `curl` don't send them.

The reason is that a browser presents its network address to every site it visits, not only to sites its user trusts.
Without this rule, a web page from anywhere on the Internet, opened in a browser on a trusted network, could make the browser fetch restricted data.
If the TDS also allows cross-origin requests, for example with an `Access-Control-Allow-Origin: *` header added for web map clients, the page could read that data and send it elsewhere.

When the TDS asks a browser on a trusted network to log in, it logs a line like this in `threddsServlet.log`:

~~~
TrustedNetworks: not skipping authentication for a web browser request (it sent the Sec-Fetch-Site header): remote=10.20.3.4 role=metarDatasets path=/thredds/fileServer/noaaport/text/metar/metar_20261129_0000.txt
~~~

For this to protect you:

* **Serve the TDS over HTTPS if any machine in a trusted range runs a web browser.**
  Browsers send the `Sec-Fetch-*` headers only over HTTPS.
  Over plain HTTP, the TDS still recognizes a page's requests to another site, which carry `Origin`, but not a [DNS rebinding](https://en.wikipedia.org/wiki/DNS_rebinding){:target="_blank"} attack, in which a page makes the browser treat the TDS as part of the page's own site.
* **A reverse proxy in front of the TDS must pass the `Origin` and `Sec-Fetch-*` headers on.**
  Apache httpd and nginx do by default.

### Auditing Requests From Trusted Networks

The TDS logs each request it serves without a login because of a trusted network in `${tds.content.root.path}/thredds/logs/restrictedAccessBypass.log`.
Each line has the client address, the role, the range that matched and the request path.
When more than one role applies to the dataset, the roles and ranges are separated by commas.
The number in brackets is the request ID, which is the same as in `threddsServlet.log`.
Each [reload](#reloading-trusted-networks) of the configuration is logged here too.

~~~
2026-12-28T14:02:11.384 -0700 [      42] remote=10.20.3.4 role=metarDatasets range=10.20.0.0/16 path=/thredds/fileServer/noaaport/text/metar/metar_20261129_0000.txt
~~~

The log starts a new file each day, and old files are not deleted, so clean it up along with the [other TDS logs](tds_logs.html).

These requests have no user name, so in the Tomcat access log they look like any anonymous request.
To also record them in a Tomcat log of their own, with status codes and sizes, add a second `AccessLogValve` to the `Host` element in `${tomcat_home}/conf/server.xml`.
Its `conditionIf` attribute makes it log only requests from trusted networks, and `%{tds.restrict.bypass}r` prints the role, or the roles separated by commas:

~~~xml
<Valve className="org.apache.catalina.valves.AccessLogValve" directory="logs"
       prefix="trustedNetworks" suffix=".log" conditionIf="tds.restrict.bypass"
       pattern="%h %t &quot;%r&quot; %s %b %{tds.restrict.bypass}r" />
~~~

Leave your main `AccessLogValve` as it is.
Don't put the word `access` in this log's `prefix`, or the [TdsMonitor](using_the_tdsmonitor_tool.html) will try to read it as the main access log.

### Security Considerations For Trusted Networks

{%include note.html content="
A trusted network replaces a password with an address. Weigh the following before you list one.
" %}

* **A range trusts every machine in it.**
  That includes machines added to it later, guest and VPN networks that share its addresses, and compromised machines.
  Many users can share one address behind NAT, carrier-grade NAT (`100.64.0.0/10`) or a corporate proxy.
  Never list a cloud provider's public ranges, where anyone can rent an address: list the specific addresses you control.
* **Requests from trusted networks have no user name.**
  Misuse can be traced only to an address, so keep `restrictedAccessBypass.log` and check it from time to time.
* **Caches.**
  The TDS marks responses to these requests `Cache-Control: private`, so that a shared cache doesn't store them.
  If a CDN or caching proxy sits in front of the TDS, make sure its rules honor that header.
* **Web browsers.**
  Requests from browsers are asked to log in, but over plain HTTP a malicious web page can still get around that check.
  If machines in a trusted range run web browsers, serve the TDS over HTTPS (see [Requests From Web Browsers](#requests-from-web-browsers)).
* **Plain HTTP.**
  Trusted networks don't require HTTPS.
  If the data must not cross a network unencrypted, only trust networks where HTTP is acceptable, or require HTTPS in front of the TDS.
* **IPv4 and IPv6.**
  A client that connects with the kind of address you didn't list is asked to log in.
  List both kinds of address for clients that have them.
* **Reloading.**
  Any user with the `tdsConfig` role can reload the trusted networks, but a reload only applies what is in `threddsConfig.xml`: it can't add a network that isn't in the file.
  Who can trust a network is therefore still decided by who can write `threddsConfig.xml`, or the file of networks it names.

### Revoking Access From Trusted Networks

Remove the `network` entry from `threddsConfig.xml` or the file of networks, or remove the whole `RestrictedAccess` element.
Then [reload the trusted networks](#reloading-trusted-networks), and check that the range is listed as `removed` in the response, or restart Tomcat.
Editing the file alone changes nothing until you do one or the other.
