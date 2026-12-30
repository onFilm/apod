package com.onfilm.apodbackend.repository;

import com.onfilm.apodbackend.model.UserFavorite;
import com.onfilm.apodbackend.model.UserFavoriteId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Repository for per-user liked APOD records.
 */
@Repository
public interface UserFavoriteRepository extends JpaRepository<UserFavorite, UserFavoriteId> {

    /**
     * Lists all liked APOD records for a user, newest first.
     *
     * @param userId Owner user ID.
     * @return Favorites sorted by APOD date descending.
     */
    List<UserFavorite> findByUserIdOrderByApodDateDesc(UUID userId);

    /**
     * Deletes a single favorite for a user and date.
     *
     * @param userId   Owner user ID.
     * @param apodDate APOD date to unlike.
     */
    void deleteByUserIdAndApodDate(UUID userId, LocalDate apodDate);
}
