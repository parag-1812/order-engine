-- ============================================================
-- V2: indexes for the hot read paths.
--
-- PostgreSQL does not index foreign-key or filter columns automatically, so
-- every "orders for this customer", "stock for this kitchen" and "items of this
-- order" lookup was a full table scan. The composite (customer_id, id) and
-- (kitchen_id, id) indexes also serve the paginated endpoints, which filter by
-- owner and sort by id DESC, without a separate sort step.
-- ============================================================

create index if not exists idx_orders_customer_id_id on orders (customer_id, id);
create index if not exists idx_orders_kitchen_id_id on orders (kitchen_id, id);
create index if not exists idx_order_items_order_id on order_items (order_id);
create index if not exists idx_inventory_kitchen_id on inventory (kitchen_id);
create index if not exists idx_kitchen_stock_kitchen_id on kitchen_stock (kitchen_id);
create index if not exists idx_supplier_stock_supplier_id on supplier_stock (supplier_id);
create index if not exists idx_sourcing_requests_order_id on sourcing_requests (order_id);
create index if not exists idx_sourcing_requests_supplier_id on sourcing_requests (supplier_id);
