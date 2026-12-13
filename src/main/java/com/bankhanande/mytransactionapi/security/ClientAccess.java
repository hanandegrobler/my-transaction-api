package com.bankhanande.mytransactionapi.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * The client rule, for {@code @PreAuthorize} on controller methods:
 * {@code @PreAuthorize("@clientAccess.canRead(authentication, #clientId)")}. The same rule as the URL check in
 * {@link SecurityConfig}: support staff and systems may read any client, a customer only the one in their token.
 */
@Component("clientAccess")
public class ClientAccess {

    public boolean canRead(Authentication caller, Integer clientId) {
        return clientId != null && Callers.canRead(caller, clientId);
    }
}
