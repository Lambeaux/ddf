/**
 * Copyright (c) Codice Foundation
 *
 * <p>This is free software: you can redistribute it and/or modify it under the terms of the GNU
 * Lesser General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or any later version.
 *
 * <p>This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details. A copy of the GNU Lesser General Public
 * License is distributed along with this program and can be found at
 * <http://www.gnu.org/licenses/lgpl.html>.
 */
package org.codice.ddf.itests.distribution;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.karaf.util.maven.Parser;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Check the shipped system repository without allowing Maven or Pax Exam to fill in missing files.
 */
@RunWith(Parameterized.class)
public class DistributionIT {
  @Parameterized.Parameters(name = "{0}")
  public static List<String> distributions() {
    return List.of("kernel.zip", "catalog.zip", "ddf.zip");
  }

  @Parameterized.Parameter public String archive;

  @Test
  public void bootstrapArtifactsArePackaged() throws Exception {
    try (var zip = FileSystems.newFileSystem(Path.of(System.getProperty(archive)))) {
      Path home;
      try (var files = Files.list(zip.getPath("/"))) {
        home = files.filter(Files::isDirectory).findFirst().orElseThrow();
      }
      Path etc = home.resolve("etc");
      Path system = home.resolve("system");
      Properties custom = properties(etc.resolve("custom.properties"));
      artifact(
          system, custom.getProperty("karaf.framework." + custom.getProperty("karaf.framework")));
      for (String bundle : properties(etc.resolve("startup.properties")).stringPropertyNames()) {
        artifact(system, bundle);
      }
      NodeList replacements =
          xml(etc.resolve("org.apache.karaf.features.xml")).getElementsByTagNameNS("*", "bundle");
      for (int i = 0; i < replacements.getLength(); i++) {
        Element bundle = (Element) replacements.item(i);
        if (bundle.hasAttribute("replacement")) {
          artifact(system, bundle.getAttribute("replacement"));
        }
      }
      Set<String> visited = new HashSet<>();
      String repos =
          properties(etc.resolve("org.apache.karaf.features.cfg"))
              .getProperty("featuresRepositories");
      for (String repo : repos.split(",")) {
        checkRepository(system, repo.trim(), visited);
      }
    }
  }

  private static void checkRepository(Path system, String uri, Set<String> visited)
      throws Exception {
    if (visited.add(uri)) {
      Element descriptor = xml(artifact(system, uri));
      NodeList repositories = descriptor.getElementsByTagNameNS("*", "repository");
      for (int i = 0; i < repositories.getLength(); i++) {
        checkRepository(system, repositories.item(i).getTextContent().trim(), visited);
      }
      // cxf-core installs this feature when the shell is present. Karaf's repository
      // assembler does not follow conditional feature dependencies.
      NodeList features = descriptor.getElementsByTagNameNS("*", "feature");
      for (int i = 0; i < features.getLength(); i++) {
        Element feature = (Element) features.item(i);
        if ("cxf-commands".equals(feature.getAttribute("name"))) {
          NodeList bundles = feature.getElementsByTagNameNS("*", "bundle");
          for (int j = 0; j < bundles.getLength(); j++) {
            artifact(system, bundles.item(j).getTextContent().trim());
          }
        }
      }
    }
  }

  private static Path artifact(Path system, String uri) throws IOException {
    Path file = system.resolve(Parser.pathFromMaven(uri));
    assertTrue(
        "Missing " + uri + " in " + system, Files.isRegularFile(file) && Files.size(file) > 0);
    return file;
  }

  private static Properties properties(Path file) throws IOException {
    Properties properties = new Properties();
    try (InputStream in = Files.newInputStream(file)) {
      properties.load(in);
    }
    return properties;
  }

  private static Element xml(Path file) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultNSInstance();
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    try (InputStream in = Files.newInputStream(file)) {
      return factory.newDocumentBuilder().parse(in).getDocumentElement();
    }
  }
}
