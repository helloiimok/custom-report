/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

import java.util.List;

/** 加密轮换协调器在同一事务中读取、预检并更新的密文存储。 */
public interface SecretRotationStore {
    List<EncryptedValue> readAll();

    void update(Long id, String ciphertext);

    record EncryptedValue(Long id, Long tenantId, String name, String ciphertext) {
    }

    interface IntegrationApps extends SecretRotationStore {
    }

    interface AiModels extends SecretRotationStore {
    }
}
