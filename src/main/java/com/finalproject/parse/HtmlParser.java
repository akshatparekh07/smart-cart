// Acc project/project/src/main/java/com/finalproject/parse/HTMLParser.java

package com.finalproject.parse; 

import java.net.MalformedURLException; 
import java.net.URI; 
import java.net.URL; 
import java.util.ArrayList;
import java.util.LinkedHashSet; 
import java.util.List; 
import java.util.Set; 
import java.util.regex.Matcher; 
import java.util.regex.Pattern; 


public final class HtmlParser { 
    // Defining reusable regular expressions for parsing HTML.
    private static final Pattern SCRIPT_OR_STYLE = Pattern.compile("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>"); 
    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->"); 
    private static final Pattern TITLE_TAG = Pattern.compile("(?is)<title[^>]*>(.*?)</title>"); 
    private static final Pattern ANCHOR_HREF = Pattern.compile("(?is)<a\\b[^>]*?\\bhref\\s*=\\s*[\"']([^\"'#]+)[\"'][^>]*>"); 
    private static final Pattern IMG_TAG = Pattern.compile("(?is)<img\\b[^>]*>"); 
    private static final Pattern IMG_SRC_ATTR = Pattern.compile("(?is)\\b(?:data-src|data-original|src)\\s*=\\s*[\"']([^\"']+)[\"']"); 
    private static final Pattern ANY_TAG = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    public static final char IMG_MARK_START = '\uE000'; 
    public static final char IMG_MARK_END = '\uE001'; 

    private HtmlParser() {}// Preventing callers from constructing a parser instance.

    // Parsing the provided HTML string and extracting its title, text content, and links.
    public static ParsedPage parse(String html, String baseUrl) { 
        if (html == null) { 
            return new ParsedPage("", "", List.of()); 
        }

        String title = extractTitle(html); 
        List<String> links = extractLinks(html, baseUrl); // Extracting all links from the HTML.

        String withoutScriptsAndStyles = SCRIPT_OR_STYLE.matcher(html).replaceAll(" "); 
        String withoutComments = COMMENT.matcher(withoutScriptsAndStyles).replaceAll(" "); 
        String withImageMarkers = markImages(withoutComments, baseUrl); 
        String withoutTags = ANY_TAG.matcher(withImageMarkers).replaceAll(" ");
        String decoded = decodeHtmlEntities(withoutTags); 
        String text = WHITESPACE.matcher(decoded).replaceAll(" ").trim(); 

        return new ParsedPage(title, text, links); 
    }

    // Replacing image tags with markers containing their resolved addresses.
    private static String markImages(String html, String baseUrl) { 
        Matcher m = IMG_TAG.matcher(html); 
        StringBuilder out = new StringBuilder(); 
        int last = 0; 
        while (m.find()) {
            out.append(html, last, m.start()); 
            String resolved = extractImageUrl(m.group(), baseUrl); 
            if (resolved != null) { 
                out.append(' ').append(IMG_MARK_START).append(resolved).append(IMG_MARK_END).append(' '); 
            } else { 
                out.append(' '); 
            }
            last = m.end();
        }
        out.append(html.substring(last));
        return out.toString(); 
    }

    // Extracting the URL of the first usable image in the provided HTML tag.
    private static String extractImageUrl(String imgTag, String baseUrl) { 
        Matcher attr = IMG_SRC_ATTR.matcher(imgTag); 
        while (attr.find()) { 
            String raw = attr.group(1).trim(); 
            if (raw.isEmpty() || raw.startsWith("data:")) { 
                continue; 
            }
            String resolvedUrl = resolve(baseUrl, raw); 
            if (resolvedUrl != null) {
                return resolvedUrl;
            }
        }
        return null; 
    }

    // Extracting the title from the provided HTML.
    private static String extractTitle(String html) { 
        Matcher m = TITLE_TAG.matcher(html); 
        if (m.find()) {
            String raw = ANY_TAG.matcher(m.group(1)).replaceAll(" "); // Removing any nested tags inside the title.
            return decodeHtmlEntities(WHITESPACE.matcher(raw).replaceAll(" ").trim()); // Normalizing title whitespace before decoding its HTML entities.
        }
        return "";
    }

    private static List<String> extractLinks(String html, String baseUrl) { 
        Set<String> seen = new LinkedHashSet<>(); // Tracking unique resolved addresses in insertion order.
        Matcher m = ANCHOR_HREF.matcher(html); 
        while (m.find()) { 
            String href = m.group(1).trim(); 
            String resolved = resolve(baseUrl, href); // Resolving the link using the page address when available.
            if (resolved != null) { 
                seen.add(resolved); 
            }
        }
        return new ArrayList<>(seen); 
    }

    private static String resolve(String baseUrl, String href) { 
        if (href.isEmpty() || href.startsWith("javascript:") || href.startsWith("mailto:")) { 
            return null; 
        }
        try {
            if (baseUrl == null) { 
                return href; 
            }
            URI resolvedUri = URI.create(baseUrl).resolve(href); 
            String protocol = resolvedUri.getScheme(); 

            if (!"http".equals(protocol) && !"https".equals(protocol)) { 
                return null; 
            }
            return resolvedUri.toURL().toString(); 
        } catch (MalformedURLException | IllegalArgumentException e) {  // Catching exceptions that may occur during URI resolution.
            return null; 
        }
    }

    // Decoding the HTML entity spellings supported by this parser.
    private static String decodeHtmlEntities(String s) { 
        return s.replace("&nbsp;", " ") 
                .replace("&amp;", "&") 
                .replace("&lt;", "<")
                .replace("&gt;", ">") 
                .replace("&quot;", "\"") 
                .replace("&#39;", "'") 
                .replace("&apos;", "'"); 
    }
}
