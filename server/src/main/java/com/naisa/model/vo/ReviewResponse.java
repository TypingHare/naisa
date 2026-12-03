package com.naisa.model.vo;

import java.beans.JavaBean;

import lombok.Getter;
import lombok.Setter;

/**
 * A venue review and its rating. A null sport ID indicates a review of the whole venue.
 *
 * @author Vincent Lai, Codex
 */
@JavaBean
@Getter
@Setter
public class ReviewResponse {
    private Long id;
    private Short rating;
    private String comment;
    private Long sportId;
}
