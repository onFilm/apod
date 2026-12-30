package com.onfilm.apodbackend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Per-user liked APOD record persisted in PostgreSQL.
 */
@Entity
@Table(name = "user_favorites")
@IdClass(UserFavoriteId.class)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserFavorite {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Id
    @Column(name = "apod_date", nullable = false)
    private LocalDate apodDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
