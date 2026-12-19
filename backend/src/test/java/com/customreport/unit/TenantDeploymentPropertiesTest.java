/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.config.TenantDeploymentMode;
import com.customreport.config.TenantDeploymentProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantDeploymentPropertiesTest {

    @Test
    void singleModeRequiresAUsableDefaultCode() {
        TenantDeploymentProperties properties = bind(Map.of(
            "app.tenant.mode", "SINGLE",
            "app.tenant.default-code", " default "
        ));

        assertThat(properties.getMode()).isEqualTo(TenantDeploymentMode.SINGLE);
        assertThat(properties.isSingleTenant()).isTrue();
        assertThat(properties.getDefaultCode()).isEqualTo("default");
    }

    @Test
    void platformModeIsNotSingleTenant() {
        TenantDeploymentProperties properties = bind(Map.of(
            "app.tenant.mode", "PLATFORM",
            "app.tenant.default-code", "default"
        ));

        assertThat(properties.getMode()).isEqualTo(TenantDeploymentMode.PLATFORM);
        assertThat(properties.isSingleTenant()).isFalse();
    }

    @Test
    void unknownModeFailsBinding() {
        assertThatThrownBy(() -> bind(Map.of(
            "app.tenant.mode", "MULTI",
            "app.tenant.default-code", "default"
        ))).isInstanceOf(Exception.class);
    }

    @Test
    void blankDefaultCodeFailsAtStartupValidation() {
        TenantDeploymentProperties properties = new TenantDeploymentProperties();
        properties.setMode(TenantDeploymentMode.SINGLE);
        properties.setDefaultCode(" ");

        assertThatThrownBy(properties::validate)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("default-code");
    }

    @Test
    void missingModeFailsAtStartupValidation() {
        TenantDeploymentProperties properties = new TenantDeploymentProperties();

        assertThatThrownBy(properties::validate)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("mode");
    }

    private TenantDeploymentProperties bind(Map<String, String> values) {
        Binder binder = new Binder(new MapConfigurationPropertySource(values));
        TenantDeploymentProperties properties = binder.bind(
            "app.tenant", Bindable.of(TenantDeploymentProperties.class)).get();
        properties.validate();
        return properties;
    }
}
