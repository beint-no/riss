package no.beint.riss;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Human-reviewed guidance for AgentsAPI. Missing guidance means unknown. */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.METHOD)
public @interface AgentOperation {
    /** Additional context names for discovery, independent of access control. */
    String[] scopes() default {};
    String[] keywords() default {};
    String[] preconditions() default {};
    String[] effects() default {};
    String retry() default "";
    Outcome[] outcomes() default {};

    @Retention(RetentionPolicy.SOURCE)
    @Target({})
    @interface Outcome {
        String condition();
        String action();
    }
}
