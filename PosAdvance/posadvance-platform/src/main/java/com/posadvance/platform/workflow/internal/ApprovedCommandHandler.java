package com.posadvance.platform.workflow.internal;
/** Trusted in-process auto-approval handler, not a reflection target supplied by a client. */
@FunctionalInterface interface ApprovedCommandHandler {Object apply() throws Throwable;}
