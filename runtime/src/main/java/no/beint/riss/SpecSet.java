package no.beint.riss;

/**
 * Compiled API documentation. Implementations are generated at compile time.
 */
public interface SpecSet {
    String name();

    /** Returns OpenAPI JSON, or null for an AgentsAPI-only document. */
    default byte[] json() {
        return null;
    }

    /** Returns the standalone AgentsAPI catalog when enabled for this document. */
    default byte[] agentsJson() {
        return null;
    }

    /** Returns an optional gzip encoding of {@link #json()}, or null when unavailable. */
    default byte[] gzipJson() {
        return null;
    }
}
