package com.remake.share.adapter.in.web;

import com.remake.share.domain.SharedRecipeReportResult;

import jakarta.validation.constraints.NotNull;

public record HandleSharedRecipeReportRequest(@NotNull SharedRecipeReportResult result) { }
