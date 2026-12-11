package com.finalproject.common;

/** Thrown when crawling or fetching a remote web page fails. */
public class CrawlException extends AppException {
    public CrawlException(String message) {
        super(502, "CRAWL_ERROR", message); // 502 is the HTTP status code for bad gateway, often used for upstream server errors
    }

    public CrawlException(String message, Throwable cause) {
        super(502, "CRAWL_ERROR", message, cause);
    }
}
