package vn.ticketbox.platform.observability;

public final class PersonalDataMask {
    private PersonalDataMask() {}

    public static String name(String value) {
        if (value == null || value.isBlank()) return "***";
        String[] parts = value.strip().split("(?U)\\s+");
        String first = initial(parts[0]) + "***";
        return parts.length == 1 ? first : first + " " + initial(parts[parts.length - 1]) + ".";
    }

    public static String email(String value) {
        if (value == null) return "***";
        int at = value.lastIndexOf('@');
        if (at <= 0 || at == value.length() - 1) return "***";
        return initial(value) + "***" + value.substring(at);
    }

    private static String initial(String value) {
        return value.substring(0, value.offsetByCodePoints(0, 1));
    }
}
