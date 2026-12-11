// File summary (Akshat Parekh): Small Chrome DevTools Protocol client over WebSocket (no Selenium); used by RetailerBrowserScraper to render pages in headless Chrome.
// Acc project/project/src/main/java/com/finalproject/scrape/ChromeSession.java

package com.finalproject.scrape; 

import com.finalproject.common.CrawlException; 
import com.finalproject.httpserver.Json; 

import java.io.IOException; 
import java.net.URI; 
import java.net.http.HttpClient; 
import java.net.http.HttpRequest; 
import java.net.http.HttpResponse; 
import java.net.http.WebSocket; 
import java.nio.charset.StandardCharsets; 
import java.nio.file.Files; 
import java.nio.file.Path; 
import java.nio.file.Paths; 
import java.time.Duration; 
import java.util.ArrayList; 
import java.util.Comparator; 
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale; 
import java.util.Map; 
import java.util.concurrent.CompletableFuture; 
import java.util.concurrent.CompletionStage; 
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException; 
import java.util.concurrent.TimeUnit; 
import java.util.concurrent.TimeoutException; 
import java.util.concurrent.atomic.AtomicInteger; 
import java.util.logging.Level; 
import java.util.logging.Logger; 
import java.util.stream.Stream; 

// Controlling a headless browser session that callers can close after scraping.
final class ChromeSession implements AutoCloseable { 

    private static final Logger LOGGER = Logger.getLogger("FinalProjectServer"); 
    private static final Duration COMMAND_TIMEOUT = Duration.ofSeconds(15); 

    private final Process process;
    private final Path profile; 
    private final WebSocket socket; 
    private final Map<Integer, CompletableFuture<Map<?, ?>>> waiting = new ConcurrentHashMap<>(); 
    private final AtomicInteger ids = new AtomicInteger(); 
    private final Thread cleanup;
    private volatile boolean dead;

    // Connecting a discovered browser page to this session.
    private ChromeSession(Process process, Path profile, HttpClient http, String pageSocket) throws Exception { 
        this.process = process;
        this.profile = profile; 
        this.socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(URI.create(pageSocket), new Listener()).get(15, TimeUnit.SECONDS); 
        this.cleanup = new Thread(() -> kill(process, profile)); 
        Runtime.getRuntime().addShutdownHook(cleanup); 
    }

    // Locating an installed Chrome, Chromium, or Edge executable.
    static Path findBrowser() { 
        List<String> candidates = new ArrayList<>(); 
        String chosen = System.getenv("SMARTCART_CHROME");

        if (chosen != null && !chosen.isBlank()) { 
            candidates.add(chosen); 
        } else { 
            candidates.add("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"); // Checking the usual macOS Chrome location.
            candidates.add("/Applications/Chromium.app/Contents/MacOS/Chromium"); // Checking the usual macOS Chromium location.
            candidates.add("/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge"); // Checking the usual macOS Edge location.
            
            // Checking system-wide and per-user installation directories on Windows.
            for (String variable : new String[] {"PROGRAMFILES", "PROGRAMFILES(X86)", "LOCALAPPDATA"}) { 
                String base = System.getenv(variable); 

                if (base != null) {
                    candidates.add(base + "\\Google\\Chrome\\Application\\chrome.exe");
                    candidates.add(base + "\\Microsoft\\Edge\\Application\\msedge.exe"); 
                }
            }
            String path = System.getenv("PATH"); 
            if (path != null) { 
                // Splitting PATH using the operating system's separator.
                for (String dir : path.split(java.io.File.pathSeparator)) { 
                    for (String name : new String[] {"google-chrome", "google-chrome-stable", "chromium", "chromium-browser"}) { 
                        candidates.add(dir + java.io.File.separator + name); // Combining the directory with each browser name.
                    }
                }
            }
        }

        // Iterating through the candidates to find a usable executable.
        for (String candidate : candidates){
            try { 
                Path p = Paths.get(candidate); 
                if (Files.isRegularFile(p) && Files.isExecutable(p)) { 
                    return p; 
                }
            } catch (RuntimeException ignored) { 
            }
        }
        return null; 
    }

    // Starts a new Chrome session with the specified browser executable and HTTP client.
    static ChromeSession start(Path browser, HttpClient http) throws CrawlException { 
        Process process = null; 
        Path profile = null; 

        try { 
            profile = Files.createTempDirectory("smartcart-browser"); 
            List<String> command = new ArrayList<>(List.of(browser.toString(), "--headless=new",
                    "--remote-debugging-port=0", "--user-data-dir=" + profile, "--no-first-run", 
                    "--no-default-browser-check", "--disable-gpu", "--disable-extensions", "--mute-audio", 
                    "--window-size=1366,900")); 
            String extra = System.getenv("SMARTCART_CHROME_FLAGS"); // Reading any additional browser flags supplied in the environment.
            if (extra != null && !extra.isBlank()) { 
                command.addAll(List.of(extra.trim().split("\\s+"))); 
            }
            command.add("about:blank"); 
            process = new ProcessBuilder(command) 
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD) 
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            Path portFile = profile.resolve("DevToolsActivePort"); 
            int port = 0; // Using zero until the browser reports a port.
            long deadline = System.currentTimeMillis() + 20_000; 
            
            while (port == 0 && System.currentTimeMillis() < deadline && process.isAlive()) { 
                if (Files.exists(portFile)) { 
                    List<String> lines = Files.readAllLines(portFile, StandardCharsets.UTF_8); 
                    if (!lines.isEmpty() && lines.get(0).trim().matches("\\d{2,5}")) { 
                        port = Integer.parseInt(lines.get(0).trim()); // Converting the port text to an integer.
                    }
                }
                if (port == 0) { 
                    Thread.sleep(100); // Waiting briefly before reading the port file again.
                }
            }
            if (port == 0) { 
                throw new CrawlException("The browser (" + browser + ") did not start."); // Reporting which browser failed to start.
            }
            String pageSocket = null; 
            
            while (pageSocket == null && System.currentTimeMillis() < deadline) { 
                HttpResponse<String> response = http.send(HttpRequest.newBuilder( 
                        URI.create("http://127.0.0.1:" + port + "/json/list")).timeout(Duration.ofSeconds(5)).build(),
                        HttpResponse.BodyHandlers.ofString()); 
                for (Object target : (List<?>) Json.parseAny(response.body())) {
                    Map<?, ?> t = (Map<?, ?>) target; 
                    if ("page".equals(t.get("type"))) { 
                        pageSocket = (String) t.get("webSocketDebuggerUrl"); 
                        break; 
                    }
                }
                if (pageSocket == null) { 
                    Thread.sleep(200); // Waiting briefly for a page target to become available.
                }
            }
            if (pageSocket == null) { 
                throw new CrawlException("The browser started but opened no page."); // Reporting that the browser started but exposed no usable page.
            }

            ChromeSession session = new ChromeSession(process, profile, http, pageSocket); 
            process = null;
            profile = null; 
            return session; 
        } catch (CrawlException e) { 
            throw e;
        } catch (InterruptedException e) { 
            Thread.currentThread().interrupt(); 
            throw new CrawlException("Cancelled", e); // Reporting the cancellation with its cause.
        } catch (Exception e) { 
            LOGGER.log(Level.WARNING, "Could not start the headless browser.", e); 
            throw new CrawlException("Could not start the browser: " + e.getMessage(), e); // Wrapping the failure for the scraper while retaining its cause.
        } finally { 
            if (process != null || profile != null) { 
                kill(process, profile); // Cleaning up resources that were never transferred to a session.
            }
        }
    }

    boolean isAlive() { 
        return !dead && process.isAlive(); 
    }

    void navigate(String url) throws CrawlException { 
        command("Page.navigate", "{\"url\":\"about:blank\"}"); 
        Map<?, ?> result = command("Page.navigate", "{\"url\":" + Json.quote(url) + "}"); 
        Object error = result.get("errorText"); 
        if (error != null && !String.valueOf(error).isEmpty()) { 
            throw new CrawlException("The page could not be opened (" + error + "): " + url); // Reporting the failed URL and the browser's reason.
        }
    }

    Object evaluate(String expression) throws CrawlException { 
        Map<?, ?> result = command("Runtime.evaluate", // Issuing the DevTools evaluation command.
                "{\"expression\":" + Json.quote(expression) + ",\"returnByValue\":true}"); // Quoting the expression and requesting its value in the reply.
        if (result.get("exceptionDetails") != null) { 
            throw new CrawlException("A script failed inside the page"); // Reporting the script failure to the caller.
        }
        Object remote = result.get("result"); // Reading the result descriptor from the reply.
        return remote instanceof Map ? ((Map<?, ?>) remote).get("value") : null; // Returning its value when available, or null otherwise.
    }

    private Map<?, ?> command(String method, String params) throws CrawlException { 
        if (!isAlive()) { 
            throw new CrawlException("The browser has stopped."); 
        }
        int id = ids.incrementAndGet(); 
        CompletableFuture<Map<?, ?>> answer = new CompletableFuture<>(); 
        waiting.put(id, answer); 
        
        try { 
            synchronized (socket) { 
                socket.sendText("{\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":" + params + "}", true).get(10, TimeUnit.SECONDS); 
            }
            Map<?, ?> message = answer.get(COMMAND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS); 
            if (message.get("error") != null) {
                throw new CrawlException("The browser refused a command: " + message.get("error")); // Reporting the error supplied by the browser.
            }
            Object result = message.get("result"); 
            return result instanceof Map ? (Map<?, ?>) result : new LinkedHashMap<>(); 
        } catch (InterruptedException e) { 
            Thread.currentThread().interrupt(); 
            throw new CrawlException("Cancelled", e); // Reporting cancellation with the original cause.
        } catch (ExecutionException e) { 
            dead = true; 
            throw new CrawlException("Lost the connection to the browser", e); // Reporting the connection failure to the scraper.
        } catch (TimeoutException e) {
            dead = true; 
            throw new CrawlException("The browser did not answer in time", e); // Reporting that the browser missed the deadline.
        } finally { 
            waiting.remove(id); // Removing the command ID from the waiting map.
        }
    }

    @Override 
    public void close() { 
        dead = true; 
        try { 
            socket.abort();
            Runtime.getRuntime().removeShutdownHook(cleanup); 
        } catch (RuntimeException e) { 
            LOGGER.log(Level.FINE, "closing browser", e); // Logging the cleanup failure for debugging.
        }
        kill(process, profile); 
    }

    private static void kill(Process process, Path profile) { 
        try { 
            if (process != null) { 
                List<ProcessHandle> children = process.descendants().collect(java.util.stream.Collectors.toList()); 
                process.destroy(); 
                if (!process.waitFor(3, TimeUnit.SECONDS)) { 
                    process.destroyForcibly(); 
                    process.waitFor(3, TimeUnit.SECONDS); // Allowing up to three more seconds for the forced stop.
                }
                children.forEach(ProcessHandle::destroyForcibly); 
            }
        } catch (InterruptedException e) { 
            Thread.currentThread().interrupt(); // Restoring the interrupted status for the caller.
        } catch (RuntimeException e) { 
            LOGGER.log(Level.FINE, "stopping browser", e); // Logging the process cleanup error.
        }
        if (profile != null) { 
            try (Stream<Path> files = Files.walk(profile)) { 
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); // Attempting to delete child paths before their parent directories.
            } catch (IOException | RuntimeException e) { 
                LOGGER.log(Level.FINE, "temporary browser folder not fully removed: " + profile, e); // Logging the profile path when cleanup raises an error.
            }
        }
    }

    private final class Listener implements WebSocket.Listener { 
        private final StringBuilder buffer = new StringBuilder(); // Accumulating text fragments until a message is complete.

        @Override 
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) { 
            try { 
                if (buffer.length() + data.length() > 40_000_000) { 
                    fail(new IOException("page too large")); 
                    return null; 
                }
                buffer.append(data); // Appending this fragment to the current message.
                if (last) { 
                    String text = buffer.toString(); 
                    buffer.setLength(0); 
                    Object message = Json.parseAny(text); 
                    if (message instanceof Map && ((Map<?, ?>) message).get("id") instanceof Double) { 
                        Map<?, ?> map = (Map<?, ?>) message; 
                        CompletableFuture<Map<?, ?>> future = waiting.get(((Double) map.get("id")).intValue()); 
                        if (future != null) { 
                            future.complete(map); // Delivering the reply to the waiting caller.
                        }
                    }
                }
            } catch (RuntimeException e) {
                LOGGER.log(Level.FINE, "reading browser message", e); // Logging the message-processing failure.
                fail(e); 
            }
            ws.request(1); 
            return null; // Finishing this callback without an asynchronous completion stage.
        }

        @Override 
        public CompletionStage<?> onClose(WebSocket ws, int status, String reason) { 
            fail(new IOException("browser closed the connection")); // Waking pending callers with a connection-closed error.
            return null; 
        }

        @Override 
        public void onError(WebSocket ws, Throwable error) { 
            fail(error); 
        }

        private void fail(Throwable error) { 
            dead = true; 
            waiting.values().forEach(f -> f.completeExceptionally(error)); 
        }
    }

    @Override 
    public String toString() { 
        return String.format(Locale.ROOT, "Chrome pid %d", process.pid()); 
    }
}
