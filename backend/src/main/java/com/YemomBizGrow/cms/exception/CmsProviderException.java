package com.YemomBizGrow.cms.exception;

import com.YemomBizGrow.common.exception.ApiException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown for sanitized, user-safe WordPress / CMS provider errors.
 * Never exposes raw upstream stack traces, credentials, or Authorization headers.
 */
public class CmsProviderException extends ApiException {

    public CmsProviderException(HttpStatus status, String errorCode, String message) {
        super(status, errorCode, message);
    }
}
