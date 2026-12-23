package com.nibe.meeting.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param root folder for uploaded files. Not a Path: Spring would refuse one that starts with "..". */
@Validated
@ConfigurationProperties("app.storage")
public record StorageProperties(@NotBlank String root) {
}
