package link.botwmcs.core.api.attribute;

import java.util.Objects;

/**
 * A stored modifier keyed by a unique source id. Adding a modifier with an existing source id replaces
 * that entry instead of stacking, so re-equipping items, relogging or dimension changes never accumulate.
 */
public record AttributeModifier(String sourceId, double amount, AttributeOperation operation) {
    public AttributeModifier {
        Objects.requireNonNull(sourceId, "sourceId");
        Objects.requireNonNull(operation, "operation");
        if (sourceId.isBlank()) {
            throw new IllegalArgumentException("sourceId must not be blank");
        }
        if (!Double.isFinite(amount)) {
            throw new IllegalArgumentException("amount must be finite for source '" + sourceId + "'");
        }
    }
}
