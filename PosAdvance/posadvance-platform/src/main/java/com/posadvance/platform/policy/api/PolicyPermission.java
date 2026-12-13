package com.posadvance.platform.policy.api;

public final class PolicyPermission {

    private PolicyPermission() {}
    
    public static final String POLICY_MANAGE = "POLICY_MANAGE"; // quan ly chinh sach
    public static final String POLICY_APPROVE = "POLICY_APPROVE"; // phe duyet
    public static final String POLICY_ASSIGN = "POLICY_ASSIGN"; // phan cong


    // Permission Catalog V2. Membership/resource guards remain mandatory.
    public static final String POLICY_AUDIT = "POLICY_AUDIT";
    public static final String POLICY_CATALOG = "POLICY_CATALOG";
    public static final String POLICY_CHANGE_REQUEST = "POLICY_CHANGE_REQUEST";
    public static final String POLICY_IMPACT_ANALYSIS = "POLICY_IMPACT_ANALYSIS";
    public static final String POLICY_LEGAL_VERIFICATION = "POLICY_LEGAL_VERIFICATION";
    public static final String POLICY_LIFECYCLE_MANAGEMENT = "POLICY_LIFECYCLE_MANAGEMENT";
    public static final String POLICY_PUBLICATION = "POLICY_PUBLICATION";
    public static final String POLICY_REGISTRY_MANAGEMENT = "POLICY_REGISTRY_MANAGEMENT";
    public static final String POLICY_REQUEST_APPROVAL = "POLICY_REQUEST_APPROVAL";
    public static final String POLICY_SIMULATION = "POLICY_SIMULATION";
    public static final String POLICY_SOURCE_MANAGEMENT = "POLICY_SOURCE_MANAGEMENT";
}
