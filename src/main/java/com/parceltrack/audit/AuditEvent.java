package com.parceltrack.audit;

/**
 * Event types written to audit_logs.event_type. Each module adds its own events here.
 * The name is what is stored, so never rename an existing constant.
 */
public enum AuditEvent {

    // ---- M3: delivery update and admin dashboard
    PARCEL_ASSIGNED("Parcel assigned to a Rider"),
    PARCEL_REASSIGNED("Parcel reassigned to another Rider"),
    DELIVERY_STATUS_CHANGED("Delivery status changed"),
    PROOF_UPLOADED("Proof-of-delivery photo uploaded"),
    PROOF_UPLOAD_REJECTED("Proof-of-delivery upload rejected"),
    PROOF_VIEWED("Proof-of-delivery photo viewed"),
    PARCEL_ACCESS_DENIED("Access to a parcel not assigned to the user"),

    // ---- M1: authentication and user management
    LOGIN_SUCCESS("Login succeeded"),
    LOGIN_FAILED("Login failed"),
    LOGOUT("User logged out"),
    SELLER_REGISTERED("Seller account registered"),
    RIDER_CREATED("Rider account created"),
    PASSWORD_CHANGED("Password changed");

    private final String label;

    AuditEvent(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
