// Acc project/project/src/main/java/com/finalproject/crawl/WebCrawler.java

package com.finalproject.crawl; 

import com.finalproject.common.CrawlException; 
import com.finalproject.common.ValidationException; 
import com.finalproject.parse.HtmlParser;
import com.finalproject.parse.ParsedPage; 

import java.io.IOException; 
import java.net.URI; 
import java.net.http.HttpClient; 
import java.net.http.HttpRequest; 
import java.net.http.HttpResponse; 
import java.time.Duration; 
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet; 
import java.util.List; 
import java.util.Set; 
import java.util.logging.Level; 
import java.util.logging.Logger;

// Defining the crawler for visiting pages in breadth-first order.
public class WebCrawler { 

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer"); 
    private static final String USER_AGENT = "COMP8547-FinalProject-Crawler/1.0 (+educational use)"; // Identifying the educational crawler in outgoing requests.

    private final HttpClient httpClient = HttpClient.newBuilder() 
            .connectTimeout(Duration.ofSeconds(8)) 
            .followRedirects(HttpClient.Redirect.NORMAL) 
            .build();

    // Grouping successful pages and skipped URLs in one result.
    public static final class CrawlResult {
        public final List<CrawledPage> pages = new ArrayList<>(); 
        public final List<String> skipped = new ArrayList<>(); 
    }

    // Starting a crawl with a seed URL, a page limit, and an optional domain restriction.
    public CrawlResult crawl(String seedUrl, int maxPages, boolean restrictToSameDomain) { 
        if (seedUrl == null || seedUrl.isBlank()) { 
            throw new ValidationException("Seed URL cannot be blank"); // Reporting the missing URL before making a request.
        }
        URI seedUri = parseUri(seedUrl); 
        String seedHost = seedUri.getHost(); 
        if (seedHost == null) { 
            throw new ValidationException("Seed URL must be an absolute http(s) URL, e.g. https://example.com"); // Reporting the expected URL format when the host is missing.
        }

        CrawlResult result = new CrawlResult();
        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(seedUri.toString());

        // Continuing while URLs remain and fewer than maxPages pages have succeeded.
        while (!queue.isEmpty() && result.pages.size() < maxPages) { 
            String next = queue.poll(); 
            if (!visited.add(next)) { 
                continue; 
            }
            try { 
                CrawledPage page = fetchAndParse(next); 
                result.pages.add(page); 
            } catch (Exception e) { // Catching a failure while processing this URL.
                LOGGER.log(Level.FINE, "Skipping page during crawl: " + next, e); 
                result.skipped.add(next + " (" + e.getMessage() + ")"); 
                continue; 
            }

            try { 
                List<String> links = fetchLinksOnly(next); 
                for (String link : links) { 
                    if (result.pages.size() + queue.size() >= maxPages) break; 
                    URI linkUri = URI.create(link); 
                    if (restrictToSameDomain && !sameDomain(linkUri.getHost(), seedHost)) { 
                        continue; 
                    }
                    if (!visited.contains(link)) {
                        queue.add(link); 
                    }
                }
            } catch (Exception e) { 
                LOGGER.log(Level.FINE, "Could not extract links from " + next, e); 
            }
        }
        return result; 
    }

    // Comparing a discovered host with the seed host.
    private boolean sameDomain(String host, String seedHost) { 
        if (host == null || seedHost == null) return false; 
        return host.equalsIgnoreCase(seedHost) || host.toLowerCase().endsWith("." + seedHost.toLowerCase()); 
    }

     // Preparing the seed URI for an HTTP or HTTPS request.
    private URI parseUri(String url) {
        try { 
            URI uri = URI.create(url.trim()); 
            if (uri.getScheme() == null) { 
                uri = URI.create("https://" + url.trim()); 
            }
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) { 
                throw new ValidationException("Only http and https URLs are supported");
            }
            return uri; 
        } catch (IllegalArgumentException e) { 
            throw new ValidationException("'" + url + "' is not a valid URL"); // Reporting which input could not be parsed.
        }
    }

    // Fetching a URL and returning its HTTP response.
    private HttpResponse<String> fetch(String url) throws IOException, InterruptedException { 
        HttpRequest request = HttpRequest.newBuilder() 
                .uri(URI.create(url)) 
                .timeout(Duration.ofSeconds(12)) 
                .header("User-Agent", USER_AGENT) 
                .GET()
                .build();
        try{
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString()); // Sending the request and reading the response body as text.
        } catch (java.net.http.HttpTimeoutException e) { 
            throw new CrawlException("Timed out fetching " + url, e); // Reporting the affected URL and preserving the original exception.
        }
    }

    // Fetching a page and converting it into a crawl result entry.
    private CrawledPage fetchAndParse(String url) throws IOException, InterruptedException { 
        HttpResponse<String> response = fetch(url); 
        if (response.statusCode() >= 400) { 
            throw new CrawlException("Got HTTP " + response.statusCode() + " for " + url); // Reporting the failing status code and URL.
        }
        String contentType = response.headers().firstValue("Content-Type").orElse(""); 
        if (!contentType.isBlank() && !contentType.toLowerCase().contains("html") 
                && !contentType.toLowerCase().contains("text")) {
            throw new CrawlException("Skipping non-HTML content-type '" + contentType + "' for " + url); // Reporting why the crawler is skipping this content type.
        }
        ParsedPage parsed = HtmlParser.parse(response.body(), url); // Extracting the title and text, using the URL to resolve relative links.
        return new CrawledPage(url, parsed.getTitle(), parsed.getText(), response.statusCode()); 
    }

    // Retrieving only the outgoing links for the next crawl steps.
    private List<String> fetchLinksOnly(String url) throws IOException, InterruptedException { 
        HttpResponse<String> response = fetch(url); 
        if (response.statusCode() >= 400) { // Checking whether this request returned an HTTP error.
            return List.of(); 
        }
        return HtmlParser.parse(response.body(), url).getLinks(); 
    }
}
