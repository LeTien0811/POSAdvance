package com.posadvance.platform.workflow.api;
import java.lang.annotation.*;
/** Service-boundary guard. Current source mutator is the auto-approved handler; manual replay requires a typed adapter. */
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
public @interface RequiresApproval {String type();String requestPermission();String approvalPermission();int storeArgument() default -1;}
