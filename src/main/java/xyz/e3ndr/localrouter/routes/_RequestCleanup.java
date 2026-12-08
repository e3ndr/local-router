package xyz.e3ndr.localrouter.routes;

import java.io.Closeable;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.RequiredArgsConstructor;
import xyz.e3ndr.localrouter.InFlight.InFlightRequest;
import xyz.e3ndr.localrouter.Pool;
import xyz.e3ndr.localrouter.db.Metrics;
import xyz.e3ndr.localrouter.metrics.MeteringInputStream;
import xyz.e3ndr.localrouter.metrics.RequestMetrics;

@RequiredArgsConstructor
class _RequestCleanup implements Closeable {
    public final Thread threadToInterrupt;

    public final AtomicBoolean isCompleted = new AtomicBoolean(false);
    public final AtomicBoolean isInterrupted = new AtomicBoolean(false);

    public InFlightRequest inFlight;
    public Pool.Ticket poolTicket;
    public RequestMetrics metrics;

    public volatile InputStream streamToClose;

    /**
     * Wraps the provider's response body so its bytes and token usage are
     * metered as they pass through to the client, and points streamToClose at
     * the wrapper.
     */
    public InputStream meter(InputStream upstream) {
        this.streamToClose = new MeteringInputStream(upstream, this.metrics, this.inFlight, this.metrics.streamed);
        return this.streamToClose;
    }

    /**
     * Stops the request-time clock once the response is fully transferred.
     */
    public void finishMetrics() {
        if (this.metrics != null) {
            this.metrics.stop();
        }
    }

    @Override
    public void close() {
        if (!this.isCompleted.compareAndSet(false, true)) {
            return;
        }

        if (this.metrics != null) {
            this.metrics.stop();
            Metrics.record(this.metrics);
        }

        if (this.inFlight != null) {
            this.inFlight.markCompleted();
        }

        if (this.poolTicket != null) {
            this.poolTicket.release();
        }

        if (this.streamToClose != null) {
            try {
                this.streamToClose.close();
            } catch (Throwable ignored) {}
        }
    }

    public void interrupt() {
        if (!this.isInterrupted.compareAndSet(false, true)) {
            return;
        }

        if (this.streamToClose != null) {
            try {
                this.streamToClose.close();
            } catch (Throwable ignored) {}
        }

        this.threadToInterrupt.interrupt();
    }

}
