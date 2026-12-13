package com.posadvance.platform.admin.internal.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="system_membership",schema="admin_schema")
public class SystemMembershipEntity {
    @Id @Column(name="id",nullable=false,updatable=false) private UUID id;
    @Column(name="keycloak_user_id",nullable=false,updatable=false,length=128) private String keycloakUserId;
    @Column(name="membership_type",nullable=false,length=32) private String membershipType;
    @Column(name="status",nullable=false,length=16) private String status;
    @Version @Column(name="revision",nullable=false) private long revision;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    @Column(name="updated_at",nullable=false) private Instant updatedAt;
    @Column(name="created_by",nullable=false,length=128,updatable=false) private String createdBy;
    @Column(name="updated_by",nullable=false,length=128) private String updatedBy;
    public UUID getId(){return id;} public void setId(UUID x){id=x;}
    public String getKeycloakUserId(){return keycloakUserId;} public void setKeycloakUserId(String x){keycloakUserId=x;}
    public String getMembershipType(){return membershipType;} public void setMembershipType(String x){membershipType=x;}
    public String getStatus(){return status;} public void setStatus(String x){status=x;}
    public long getRevision(){return revision;}
    public Instant getCreatedAt(){return createdAt;} public void setCreatedAt(Instant x){createdAt=x;}
    public Instant getUpdatedAt(){return updatedAt;} public void setUpdatedAt(Instant x){updatedAt=x;}
    public String getCreatedBy(){return createdBy;} public void setCreatedBy(String x){createdBy=x;}
    public String getUpdatedBy(){return updatedBy;} public void setUpdatedBy(String x){updatedBy=x;}
}
