import com.xiyue.aichatpractice.SeedreamClient;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import kotlin.ResultKt;
import kotlin.coroutines.*;

// Uses the compiled app client, intercepting its fixed HTTPS URL without opening a socket.
class SeedreamTransportSmoke {
    static int attempts;
    static int abortStage = 1;
    static final String ENDPOINT = "https://ark.cn-beijing.volces.com/api/v3/images/generations";
    static final String PROMPT = "\u7ed9\u6211\u751f\u6210\u4e00\u5f20\u5173\u4e8e\u82b1\u7684\u56fe\u7247";

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> new URLStreamHandler() {
            protected URLConnection openConnection(URL url) {
                if (!url.toString().equals(ENDPOINT)) throw new AssertionError("Unexpected endpoint");
                ++attempts;
                return new HttpURLConnection(url) {
                    final ByteArrayOutputStream body = new ByteArrayOutputStream();
                    public void connect() {}
                    public void disconnect() {}
                    public boolean usingProxy() { return false; }
                    public OutputStream getOutputStream() throws IOException {
                        if (abortStage == 1) throw new SocketException("Software caused connection abort");
                        return body;
                    }
                    public int getResponseCode() throws IOException {
                        if (!getRequestMethod().equals("POST") || getInstanceFollowRedirects() ||
                            !body.toString(StandardCharsets.UTF_8).contains(PROMPT)) {
                            throw new AssertionError("Invalid request or redirect policy");
                        }
                        if (abortStage == 2) throw new SocketException("Software caused connection abort");
                        if (abortStage == 4) return 403;
                        return 200;
                    }
                    public InputStream getInputStream() throws IOException {
                        if (abortStage == 3) throw new SocketException("Software caused connection abort");
                        return new ByteArrayInputStream("{\"data\":[{\"b64_json\":\"/9j/2Q==\"}]}".getBytes(StandardCharsets.UTF_8));
                    }
                };
            }
        });
        String[] expected = {"\u8fde\u63a5\u5e76\u53d1\u9001\u8bf7\u6c42", "\u7b49\u5f85\u670d\u52a1\u54cd\u5e94", "\u63a5\u6536\u56fe\u7247\u6570\u636e", "API Key"};
        for (int i = 0; i < expected.length; i++) {
            abortStage = i + 1;
            try {
                generate();
                throw new AssertionError("Expected failure at stage " + abortStage);
            } catch (ExecutionException error) {
                String message = error.getCause().getMessage();
                if (message == null || !message.contains("Seedream") || !message.contains(expected[i]) || message.contains("connection abort")) {
                    throw new AssertionError("Unexpected failure at stage " + abortStage + ": " + message);
                }
            }
            if (attempts != i + 1) throw new AssertionError("Unexpected retry");
        }
        abortStage = 0;
        if (generate().length != 4 || attempts != 5) throw new AssertionError("Invalid success fixture");
        System.out.println("Seedream transport: PASS (3 disconnect stages, HTTP 403, no retry, response decoding)");
    }

    static byte[] generate() throws Exception {
        var future = new CompletableFuture<byte[]>();
        var r = SeedreamClient.INSTANCE.generate("offline-fixture", PROMPT, new Continuation<byte[]>() {
            public CoroutineContext getContext() { return EmptyCoroutineContext.INSTANCE; }
            public void resumeWith(Object result) {
                try { ResultKt.throwOnFailure(result); future.complete((byte[]) result); }
                catch (Throwable failure) { future.completeExceptionally(failure); }
            }
        });
        return r instanceof byte[] ? (byte[]) r : future.get(5, TimeUnit.SECONDS);
    }
}
