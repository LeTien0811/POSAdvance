package com.posadvance.platform.authorization.internal.repository.authorizationDecisions;

import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.authorization.internal.entity.AuthorizationDecisions;


public interface  AuthorizationDecisionsRepository extends JpaRepository<AuthorizationDecisions, String> {
    
}
