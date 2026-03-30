package com.boot41.cardplatform.entity.card;

import com.boot41.cardplatform.entity.onboarding.UserEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
@Table(name = "cp_cards")
public class CardEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "bank_partner_id", nullable = false)
    private BankPartnerEntity bankPartner;

    @Column(name = "stripe_payment_method_id_encrypted", nullable = false, columnDefinition = "TEXT")
    private String stripePaymentMethodIdEncrypted;

    @Column(name = "stripe_payment_method_id_hash", nullable = false, unique = true, length = 128)
    private String stripePaymentMethodIdHash;

    @Column(name = "card_fingerprint_encrypted", columnDefinition = "TEXT")
    private String cardFingerprintEncrypted;

    @Column(name = "card_fingerprint_hash", length = 128)
    private String cardFingerprintHash;

    @Column(name = "card_brand", length = 30)
    private String cardBrand;

    @Column(name = "last4", nullable = false, length = 4)
    private String last4;

    @Column(name = "exp_month", nullable = false)
    private Integer expMonth;

    @Column(name = "exp_year", nullable = false)
    private Integer expYear;

    @Enumerated(EnumType.STRING)
    @Column(name = "card_tier", nullable = false, length = 20)
    private CardTier cardTier;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CardStatus status;

    @Column(name = "is_default", nullable = false)
    private boolean defaultCard;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}
