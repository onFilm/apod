package com.onfilm.apodbackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Composite primary key for {@link UserFavorite}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserFavoriteId implements Serializable {
    private UUID userId;
    private LocalDate apodDate;
}
