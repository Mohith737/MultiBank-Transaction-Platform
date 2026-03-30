package com.boot41.cardplatform.entity.dispute;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Getter
@Setter
@Entity
@Table(name = "cp_dispute_evidence")
public class DisputeEvidenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "dispute_id", nullable = false, unique = true)
    private DisputeEntity dispute;

    @Column(name = "product_description", columnDefinition = "TEXT")
    private String productDescription;

    @Column(name = "customer_communication", columnDefinition = "TEXT")
    private String customerCommunication;

    @Column(name = "refund_policy", columnDefinition = "TEXT")
    private String refundPolicy;

    @Column(name = "shipping_tracking_number", length = 120)
    private String shippingTrackingNumber;

    @Column(name = "uncategorized_text", columnDefinition = "TEXT")
    private String uncategorizedText;

    @Column(name = "submitted_to_stripe", nullable = false)
    private boolean submittedToStripe;

    @Column(name = "last_submitted_at")
    private OffsetDateTime lastSubmittedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}
