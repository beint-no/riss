package no.beint.riss;

/**
 * A compiled OpenAPI 3.1 document. Implementations are generated at compile time.
 */
public interface SpecSet {
    String name();

    byte[] json();

    /** Returns the standalone AgentsAPI catalog when enabled for this document. */
    default byte[] agentsJson() {
        return null;
    }

    /** Returns an optional gzip encoding of {@link #json()}, or null when unavailable. */
    default byte[] gzipJson() {
        return null;
    }
}
