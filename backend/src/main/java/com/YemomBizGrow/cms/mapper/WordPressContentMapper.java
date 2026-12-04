package com.YemomBizGrow.cms.mapper;

import com.YemomBizGrow.cms.client.WordPressApiModels.WpPage;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPost;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpRenderedRawField;
import com.YemomBizGrow.cms.dto.WordPressPageResponse;
import com.YemomBizGrow.cms.dto.WordPressPostResponse;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class WordPressContentMapper {

    public WordPressPostResponse toPostResponse(WpPost post, String siteUrl) {
        boolean rawEditable = post.title() != null && post.title().raw() != null
                && post.content() != null && post.content().raw() != null;
        return new WordPressPostResponse(
                post.id(),
                post.date(),
                post.modified(),
                post.slug(),
                post.status(),
                post.link(),
                buildPreviewUrl(post.id(), post.status(), post.link(), siteUrl, false),
                rawValue(post.title()),
                renderedValue(post.title()),
                rawValue(post.content()),
                renderedValue(post.content()),
                rawValue(post.excerpt()),
                renderedValue(post.excerpt()),
                rawEditable,
                post.author(),
                post.featuredMedia(),
                post.categories() != null ? post.categories() : List.of(),
                post.tags() != null ? post.tags() : List.of()
        );
    }

    public WordPressPageResponse toPageResponse(WpPage page, String siteUrl) {
        boolean rawEditable = page.title() != null && page.title().raw() != null
                && page.content() != null && page.content().raw() != null;
        return new WordPressPageResponse(
                page.id(),
                page.date(),
                page.modified(),
                page.slug(),
                page.status(),
                page.link(),
                buildPreviewUrl(page.id(), page.status(), page.link(), siteUrl, true),
                rawValue(page.title()),
                renderedValue(page.title()),
                rawValue(page.content()),
                renderedValue(page.content()),
                rawValue(page.excerpt()),
                renderedValue(page.excerpt()),
                rawEditable,
                page.author(),
                page.featuredMedia(),
                page.parent(),
                page.template()
        );
    }

    private String rawValue(WpRenderedRawField field) {
        return field != null ? field.raw() : null;
    }

    private String renderedValue(WpRenderedRawField field) {
        return field != null ? field.rendered() : null;
    }

    private String buildPreviewUrl(Long id, String status, String link, String siteUrl, boolean isPage) {
        if (link != null && !link.isBlank()) {
            if ("publish".equalsIgnoreCase(status)) {
                return link;
            }
            if (link.contains("preview=true")) {
                return link;
            }
            return link + (link.contains("?") ? "&preview=true" : "?preview=true");
        }
        if (id != null && siteUrl != null) {
            return siteUrl + (isPage ? "/?page_id=" : "/?p=") + id + "&preview=true";
        }
        return null;
    }
}
