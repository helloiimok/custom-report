/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.BizException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 授权拒绝的可识别原因。
 * <p>
 * 前端需要区分"功能未开通"和"缺少业务权限"，两者的 HTTP 状态都是 403。
 * 这里只在响应 data 中附加原因标识，不改变既有 {@code R<T>} 结构与业务码，
 * 旧客户端忽略未知字段即可继续工作。
 */
public final class LicenseDenial {

    /** 响应 data 中标记授权拒绝的原因值。 */
    public static final String REASON = "LICENSE_FEATURE_REQUIRED";

    /** data 中标记被拒绝的功能 key。 */
    public static final String FEATURE_FIELD = "feature";

    /** data 中标记原因字段。 */
    public static final String REASON_FIELD = "reason";

    private LicenseDenial() {
    }

    /** 构造带授权原因标识的 403 业务异常。 */
    public static BizException exception(LicenseFeature feature, String message) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put(REASON_FIELD, REASON);
        details.put(FEATURE_FIELD, feature == null ? null : feature.getKey());
        return new BizException(403, message, details);
    }

    /** 判定某个业务异常是否是授权拒绝（而不是普通权限 403）。 */
    public static boolean isLicenseDenial(BizException exception) {
        if (exception == null || exception.getDetails() == null) {
            return false;
        }
        return REASON.equals(exception.getDetails().get(REASON_FIELD));
    }
}
