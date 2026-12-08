package com.naisa.model.dto;

import java.beans.JavaBean;
import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.naisa.util.EarthCoordinates.WithLatitudeAndLongitude;

import lombok.Getter;
import lombok.Setter;

/**
 * Parameters for creating a venue.
 *
 * <p>
 * A venue may optionally be created with one sport offering. Supplying {@code sportId} requires
 * {@code hourlyPrice} and {@code isIndoor}, because every offering stores both; {@code hasLighting}
 * stays optional, and null means unknown. The sport fields are rejected unless {@code sportId} is
 * present. This request does not include opening intervals.
 *
 * @author Vincent Lai, Codex, James Chen, Vincent Lai, Claude
 */
@JavaBean
@Getter
@Setter
public class CreateVenueRequest implements WithLatitudeAndLongitude {
    @NotBlank
    @Size(max = 255)
    private String name;

    @NotBlank
    @Size(max = 255)
    private String address;

    @NotNull
    @DecimalMin("-90")
    @DecimalMax("90")
    private Double latitude;

    @NotNull
    @DecimalMin("-180")
    @DecimalMax("180")
    private Double longitude;

    @NotBlank
    @Size(max = 32)
    private String timezone;

    @Positive
    private Long sportId;

    @DecimalMin("0.00")
    @Digits(integer = 10, fraction = 2)
    private BigDecimal hourlyPrice;

    private Boolean isIndoor;

    private Boolean hasLighting;
}
