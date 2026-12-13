package com.github.dockerjava.zerodep;

import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.transport.SSLConfig;
import java.io.IOException;
import java.net.URI;

/**
 * Test-scope adapter that keeps Testcontainers' transport contract while using the non-shaded
 * Apache HttpClient 5 implementation pinned to patched versions (AC-019).
 */
public final class ZerodepDockerHttpClient implements DockerHttpClient {

    private final ApacheDockerHttpClient delegate;

    private ZerodepDockerHttpClient(Builder builder) {
        this.delegate = new ApacheDockerHttpClient.Builder()
                .dockerHost(builder.dockerHost)
                .sslConfig(builder.sslConfig)
                .build();
    }

    @Override
    public Response execute(Request request) {
        return delegate.execute(request);
    }

    @Override
    public void close() throws IOException {
        delegate.close();
    }

    /**
     * Mirrors the builder API expected by Testcontainers.
     */
    public static final class Builder {

        private URI dockerHost;
        private SSLConfig sslConfig;

        public Builder dockerHost(URI dockerHost) {
            this.dockerHost = dockerHost;
            return this;
        }

        public Builder sslConfig(SSLConfig sslConfig) {
            this.sslConfig = sslConfig;
            return this;
        }

        public ZerodepDockerHttpClient build() {
            return new ZerodepDockerHttpClient(this);
        }
    }
}
