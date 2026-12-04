package com.YemomBizGrow.cms.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * Wire models matching the official WordPress REST API (/wp-json and /wp-json/wp/v2/*).
 */
public final class WordPressApiModels {

    private WordPressApiModels() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpSiteIndex(
            String name,
            String description,
            String url,
            List<String> namespaces
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpUser(
            Long id,
            String name,
            String username,
            String slug,
            List<String> roles,
            Map<String, Boolean> capabilities
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpRenderedRawField(
            String raw,
            String rendered
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpPost(
            Long id,
            String date,
            @JsonProperty("date_gmt") String dateGmt,
            String modified,
            @JsonProperty("modified_gmt") String modifiedGmt,
            String slug,
            String status,
            String link,
            WpRenderedRawField title,
            WpRenderedRawField content,
            WpRenderedRawField excerpt,
            Long author,
            @JsonProperty("featured_media") Long featuredMedia,
            List<Long> categories,
            List<Long> tags
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpPage(
            Long id,
            String date,
            @JsonProperty("date_gmt") String dateGmt,
            String modified,
            @JsonProperty("modified_gmt") String modifiedGmt,
            String slug,
            String status,
            String link,
            WpRenderedRawField title,
            WpRenderedRawField content,
            WpRenderedRawField excerpt,
            Long author,
            @JsonProperty("featured_media") Long featuredMedia,
            Long parent,
            String template
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpDeleteResult(
            boolean deleted,
            WpPost previous
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WpErrorBody(
            String code,
            String message
    ) {
    }

    public record WpPagedList<T>(
            List<T> items,
            long total,
            int totalPages
    ) {
    }
}
