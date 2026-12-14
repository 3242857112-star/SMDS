package com.dormitory.foundation.support;

import org.springframework.core.env.ConfigurableEnvironment;

/** Operational approval switch; not a cryptographic permission or JVM sandbox. */
public final class RealDatabaseAuthorization {
    public static final String REQUEST_ID = "SMDS-FOUNDATION-DB-20261205";
    public static final String AUTH_REQUEST_ID = "SMDS-FOUNDATION-AUTH-IT";
    private RealDatabaseAuthorization() { }
    public static boolean approved(ConfigurableEnvironment env) {
        TestDatabaseGuard.auditPropertySources(env);
        return (switch (System.getProperty("smds.it.phase", "")) {
            case "MAPPER" -> "SMDS-FOUNDATION-MAPPER-IT";
            case "AUTH" -> AUTH_REQUEST_ID;
            default -> REQUEST_ID;
        })
                .equals(env.getProperty("TEST_DB_APPROVAL_ID"))
                && "true".equals(System.getProperty("smds.it.real-authorized"));
    }
}
