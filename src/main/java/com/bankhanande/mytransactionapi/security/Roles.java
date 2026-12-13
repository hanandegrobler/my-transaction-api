package com.bankhanande.mytransactionapi.security;

/**
 * The roles a caller can have: Keycloak realm roles, as Spring Security authorities. The realm role rules-admin becomes
 * ROLE_RULES_ADMIN (see {@link KeycloakRolesConverter}).
 */
public final class Roles {

    /** Reads only their own transactions: the client number in their token. */
    public static final String CUSTOMER = "CUSTOMER";

    /** Staff and other systems: read any client's transactions. */
    public static final String SUPPORT = "SUPPORT";

    /** Maintains the category rules: reads the uncategorised report. */
    public static final String RULES_ADMIN = "RULES_ADMIN";

    private Roles() {}
}
