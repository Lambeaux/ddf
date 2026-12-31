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
package org.codice.ddf.itests.kernel;

import static org.codice.ddf.test.common.configurators.KarafOptions.overridePaxExamJUnitHamcrest;
import static org.codice.ddf.test.common.options.DistributionOptions.kernelDistributionOption;
import static org.codice.ddf.test.common.options.LoggingOptions.defaultLogging;
import static org.codice.ddf.test.common.options.PortOptions.defaultPortsOptions;
import static org.codice.ddf.test.common.options.VmOptions.defaultVmOptions;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.ops4j.pax.exam.CoreOptions.options;
import static org.ops4j.pax.exam.karaf.options.KarafDistributionOption.editConfigurationFilePut;

import java.util.Arrays;
import javax.inject.Inject;
import org.apache.karaf.features.BootFinished;
import org.apache.karaf.features.FeaturesService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.ops4j.pax.exam.Configuration;
import org.ops4j.pax.exam.Option;
import org.ops4j.pax.exam.junit.PaxExam;
import org.ops4j.pax.exam.spi.reactors.ExamReactorStrategy;
import org.ops4j.pax.exam.spi.reactors.PerClass;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.service.condpermadmin.ConditionalPermissionAdmin;
import org.osgi.util.tracker.ServiceTracker;

@RunWith(PaxExam.class)
@ExamReactorStrategy(PerClass.class)
public class ITKernelBase {

  @Inject private BundleContext context;

  @Inject private FeaturesService features;

  @Configuration
  public static Option[] examConfiguration() {
    return options(
        kernelDistributionOption(),
        defaultVmOptions(),
        defaultPortsOptions(),
        defaultLogging(),
        overridePaxExamJUnitHamcrest(),
        editConfigurationFilePut(
            "etc/org.apache.karaf.features.cfg", "featuresBoot", "kernel-base"));
  }

  @Test
  public void bootWithoutWebThenInstallKernel() throws Exception {
    assertThat(context.getServiceReference(BootFinished.class), notNullValue());
    assertThat(features.isInstalled(features.getFeature("kernel-base")), is(true));
    assertThat(features.isInstalled(features.getFeature("kernel-web")), is(false));
    assertThat(
        Arrays.stream(context.getBundles())
            .map(Bundle::getSymbolicName)
            .noneMatch(name -> name.startsWith("org.ops4j.pax.web.")),
        is(true));
    assertThat(context.getServiceReference(ConditionalPermissionAdmin.class), notNullValue());
    assertThat(
        context.getAllServiceReferences(
            "org.apache.felix.cm.PersistenceManager", "(name=CodicePM)"),
        notNullValue());
    assertThat(
        context.getServiceReference("org.apache.karaf.config.core.ConfigRepository"),
        notNullValue());

    var http =
        new ServiceTracker<>(context, "org.osgi.service.http.runtime.HttpServiceRuntime", null);
    features.installFeature("kernel");
    try {
      assertThat(features.isInstalled(features.getFeature("kernel-web")), is(true));
      // Pax Web registers the HTTP service asynchronously after the feature is installed.
      http.open(true);
      assertThat(http.waitForService(30000), notNullValue());
    } finally {
      http.close();
      features.uninstallFeature("kernel");
    }
  }
}
