package com.starfish.core.util;

import com.google.common.base.Strings;
import com.starfish.common.trace.Trace;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.CollectionUtils;
import org.springframework.web.client.RestClient;

import javax.net.ssl.*;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.util.Map;

/**
 * RestClientUtil
 *
 * @author sunkolin
 * @version 1.0.0
 * @since 2026-12-11
 */
@SuppressWarnings("unused")
public class RestClientUtil {

    private static final RestClient REST_CLIENT;

    private static final RestClient SSL_REST_CLIENT;

    private static final int CONNECT_TIMEOUT = 3000;

    private static final int READ_TIMEOUT = 3000;

    static {
        SimpleClientHttpRequestFactory simpleClientHttpRequestFactory = new SimpleClientHttpRequestFactory();
        simpleClientHttpRequestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        simpleClientHttpRequestFactory.setReadTimeout(READ_TIMEOUT);
        REST_CLIENT = RestClient.builder().requestFactory(simpleClientHttpRequestFactory).build();

        SslHttpRequestFactory factory = new SslHttpRequestFactory(true);
        factory.setReadTimeout(CONNECT_TIMEOUT);
        factory.setConnectTimeout(READ_TIMEOUT);
        SSL_REST_CLIENT = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 发起http请求
     *
     * @param url          请求地址
     * @param method       方法
     * @param params       参数
     * @param headers      headers
     * @param body         请求体
     * @param responseType 返回类型
     * @param <T>          T
     * @return 结果
     */
    public static <T> ResponseEntity<T> exchange(String url, HttpMethod method, Map<String, String> headers, Map<String, String> params, String body, Class<T> responseType) {
        return doExchange(REST_CLIENT, url, method, headers, params, body, responseType);
    }

    /**
     * 发起http请求，支持跳过SSL证书，<a href="https://blog.csdn.net/weixin_39982274/article/details/88818213">参考文档</a>
     *
     * @param url          请求地址
     * @param method       方法
     * @param params       参数
     * @param headers      headers
     * @param body         请求体
     * @param responseType 返回类型
     * @param <T>          T
     * @return 结果
     */
    public static <T> ResponseEntity<T> exchangeSkipSsl(String url, HttpMethod method, Map<String, String> headers, Map<String, String> params, String body, Class<T> responseType) {
        return doExchange(SSL_REST_CLIENT, url, method, headers, params, body, responseType);
    }

    private static <T> ResponseEntity<T> doExchange(RestClient client, String url, HttpMethod method, Map<String, String> headers, Map<String, String> params, String body, Class<T> responseType) {
        url = StringUtil.contact(url, params);
        HttpHeaders httpHeaders = new HttpHeaders();
        if (!CollectionUtils.isEmpty(headers)) {
            httpHeaders.setAll(headers);
        }
        String traceId = Trace.getTraceId();
        httpHeaders.add(Trace.TRACE_ID_NAME, traceId);
        if (!Strings.isNullOrEmpty(body)) {
            httpHeaders.setContentType(MediaType.APPLICATION_JSON);
        }

        RestClient.RequestHeadersSpec<?> spec;
        if (method == HttpMethod.GET) {
            spec = client.get().uri(url);
        } else if (method == HttpMethod.HEAD) {
            spec = client.head().uri(url);
        } else if (method == HttpMethod.OPTIONS) {
            spec = client.options().uri(url);
        } else if (method == HttpMethod.POST) {
            spec = client.post().uri(url);
        } else if (method == HttpMethod.PUT) {
            spec = client.put().uri(url);
        } else if (method == HttpMethod.PATCH) {
            spec = client.patch().uri(url);
        } else if (method == HttpMethod.DELETE) {
            spec = client.delete().uri(url);
        } else {
            throw new IllegalArgumentException("Unsupported HTTP method: " + method);
        }

        spec = spec.headers(h -> h.putAll(httpHeaders));
        if (spec instanceof RestClient.RequestBodySpec bodySpec && !Strings.isNullOrEmpty(body)) {
            bodySpec.body(body);
        }
        return spec.retrieve().toEntity(responseType);
    }

    static class SslHttpRequestFactory extends SimpleClientHttpRequestFactory {

        private final boolean skipSsl;

        public SslHttpRequestFactory(boolean skipSsl) {
            System.setProperty("jsse.enableSNIExtension", "false");
            this.skipSsl = skipSsl;
        }

        @Override
        protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
            if (connection instanceof HttpsURLConnection httpsUrlConnection) {
                prepareHttpsConnection(httpsUrlConnection);
            }
            super.prepareConnection(connection, httpMethod);
        }

        private void prepareHttpsConnection(HttpsURLConnection connection) {
            connection.setHostnameVerifier(new SkipHostnameVerifier(skipSsl));
            try {
                connection.setSSLSocketFactory(createSslSocketFactory());
            } catch (Exception ex) {
                // Ignore
            }
        }

        private SSLSocketFactory createSslSocketFactory() throws NoSuchAlgorithmException, KeyManagementException {
            SSLContext context = SSLContext.getInstance("TLSv1.2");
            context.init(null, new TrustManager[]{new SkipX509TrustManager(skipSsl)}, new SecureRandom());
            return context.getSocketFactory();
        }

        private static class SkipHostnameVerifier implements HostnameVerifier {

            private final boolean skipSsl;

            public SkipHostnameVerifier(boolean skipSsl) {
                this.skipSsl = skipSsl;
            }

            @Override
            public boolean verify(String hostname, SSLSession sslSession) {
                return skipSsl;
            }

        }

        private static class SkipX509TrustManager implements X509TrustManager {

            private final boolean skipSsl;

            public SkipX509TrustManager(boolean skipSsl) {
                this.skipSsl = skipSsl;
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateNotYetValidException, CertificateExpiredException {
                if (!skipSsl && chain != null) {
                    for (X509Certificate certificate : chain) {
                        certificate.checkValidity();
                    }
                }
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateNotYetValidException, CertificateExpiredException {
                if (!skipSsl && chain != null) {
                    for (X509Certificate certificate : chain) {
                        certificate.checkValidity();
                    }
                }
            }

        }

    }

}