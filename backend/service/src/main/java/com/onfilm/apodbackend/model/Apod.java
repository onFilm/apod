package com.onfilm.apodbackend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/**
 * Represents an Astronomy Picture of the Day (APOD) entry.
 */
@Entity
@Table(name = "apod")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Apod {
    @Id
    private LocalDate date;
    @Column(columnDefinition = "TEXT")
    private String title;
    @Column(columnDefinition = "TEXT")
    private String credit;
    @Column(columnDefinition = "TEXT")
    private String explanation;
    @Column(columnDefinition = "TEXT")
    private String hdurl;
    @JsonProperty("service_version")
    @Column(name = "service_version", length = 32)
    private String serviceVersion;
    @Column(columnDefinition = "TEXT")
    private String copyright;
    @JsonProperty("media_type")
    @Column(name = "media_type", length = 32)
    private String mediaType;
    @Column(columnDefinition = "TEXT")
    private String url;
}
