package com.ferp.backend.service;

import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

@Service
public class SessionRevocationService {

    private final SessionRegistry sessionRegistry;

    public SessionRevocationService(
            SessionRegistry sessionRegistry) {

        this.sessionRegistry = sessionRegistry;
    }

    public void revokeAllSessions(String username) {

        for (Object principal : sessionRegistry.getAllPrincipals()) {

            if (principal instanceof UserDetails userDetails
                    && userDetails.getUsername().equals(username)) {

                for (SessionInformation session :
                        sessionRegistry.getAllSessions(principal, false)) {

                    session.expireNow();
                }
            }
        }
    }
}
