WITH oversell AS (
    SELECT id FROM inventory.ticket_types WHERE sold_qty + held_qty > total_qty
), sold_mismatch AS (
    SELECT i.id
    FROM inventory.ticket_types i
    LEFT JOIN (SELECT ticket_type_id, count(*) AS qty FROM app.tickets GROUP BY ticket_type_id) t
        ON t.ticket_type_id = i.id
    WHERE i.sold_qty <> coalesce(t.qty, 0)
), paid_events AS (
    SELECT (serialized_event::jsonb ->> 'orderId')::uuid AS order_id, count(*) AS transitions
    FROM app.event_publication
    WHERE event_type LIKE '%$OrderPaid'
    GROUP BY 1
), paid_mismatch AS (
    SELECT coalesce(o.id, e.order_id)
    FROM app.orders o FULL JOIN paid_events e ON e.order_id = o.id
    WHERE coalesce(o.status = 'paid', false) <>
          (coalesce(e.transitions, 0) = 1)
       OR coalesce(e.transitions, 0) > 1
), duplicate_tickets AS (
    SELECT code FROM app.tickets GROUP BY code HAVING count(*) > 1
    UNION ALL
    SELECT order_item_id::text FROM app.tickets GROUP BY order_item_id, seq HAVING count(*) > 1
), invalid_webhooks AS (
    SELECT id FROM app.payments WHERE provider_txn_id LIKE 'load-invalid-%'
), webhook_not_paid AS (
    SELECT p.id
    FROM app.payments p LEFT JOIN app.orders o ON p.order_id = o.id
    WHERE p.provider_txn_id LIKE 'load-valid-%'
      AND (o.status IS DISTINCT FROM 'paid' OR o.payment_id IS DISTINCT FROM p.id)
)
SELECT 'AC7 oversell', count(*) FROM oversell
UNION ALL SELECT 'AC8 sold quantity differs from issued tickets', count(*) FROM sold_mismatch
UNION ALL SELECT 'AC9 paid transitions differ from expected', count(*) FROM paid_mismatch
UNION ALL SELECT 'AC9 duplicate tickets', count(*) FROM duplicate_tickets
UNION ALL SELECT 'Invalid webhook stored', count(*) FROM invalid_webhooks
UNION ALL SELECT 'Valid storm webhook did not pay expected order', count(*) FROM webhook_not_paid;
