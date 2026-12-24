package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.web.Identifiers;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tells which filters of a list request the network copy can answer. The controller splits texts at commas, trims
 * them, ignores blank ones and rejects invalid IDs and limits. The copy does not repeat that, so requests with such
 * filters go to the controller. The same applies to values that this version does not know. A missing filter is always
 * answerable.
 */
public final class AnswerableFilters {

    private static final int HIGHEST_LIMIT = 500;

    private AnswerableFilters() {
    }

    public static boolean isAnswerableText(@Nullable String text) {
        if (text == null) {
            return true;
        }
        return !text.isBlank() && !text.contains(",") && text.equals(text.trim());
    }

    public static boolean areAnswerableTexts(@Nullable List<String> texts) {
        return texts == null || texts.stream().allMatch(AnswerableFilters::isAnswerableText);
    }

    public static boolean isAnswerableId(@Nullable String id) {
        return id == null || Identifiers.isUuid(id);
    }

    public static boolean areAnswerableIds(@Nullable List<String> ids) {
        return ids == null || ids.stream().allMatch(AnswerableFilters::isAnswerableId);
    }

    public static boolean isAnswerableLimit(@Nullable Integer limit) {
        return limit == null || (limit >= 1 && limit <= HIGHEST_LIMIT);
    }
}
