package vn.ticketbox.platform.observability;

public final class MetricNames {
    private MetricNames() {}

    public static final String QUEUE_WAITING = "ticketbox_queue_waiting";
    public static final String QUEUE_ADMITTED = "ticketbox_queue_admitted_total";
    public static final String QUEUE_DROPPED = "ticketbox_queue_dropped_total";
    public static final String INVENTORY_AVAILABLE = "ticketbox_inventory_available";
    public static final String HOLDS = "ticketbox_holds_total";
    public static final String HOLDS_RELEASED = "ticketbox_holds_released_total";
    public static final String SHOWTIME_INFO = "ticketbox_showtime_info";
    public static final String TICKET_TYPE_INFO = "ticketbox_ticket_type_info";
    public static final String ORDERS = "ticketbox_orders_total";
    public static final String WEBHOOKS = "ticketbox_payment_webhooks_total";
    public static final String SCANS = "ticketbox_checkin_scans_total";
    public static final String PROBLEM = "ticketbox_problem_total";
    public static final String RATE_LIMIT = "ticketbox_ratelimit_rejected_total";
    public static final String RATE_LIMIT_FAILOPEN = "ticketbox_ratelimit_failopen_total";
    public static final String TURNSTILE_UNAVAILABLE = "ticketbox_turnstile_unavailable_total";
    public static final String INVENTORY_CORRECTIONS =
            "ticketbox_inventory_reconcile_corrections_total";
}
