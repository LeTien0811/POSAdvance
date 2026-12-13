package com.posadvance.platform.common.context;
public record AuthenticatedIdentity(String userId,String email,boolean emailVerified) {}
