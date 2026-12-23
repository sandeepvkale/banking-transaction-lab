INSERT INTO customer(id,name) VALUES (1,'Alice Demo'),(2,'Bob Demo'),(3,'Utility Merchant') ON CONFLICT DO NOTHING;
INSERT INTO account(id,customer_id,name,balance) VALUES
 (101,1,'Alice Current',1000),(102,2,'Bob Current',500),(103,3,'Utility Settlement',0),(104,1,'Alice Savings',250)
 ON CONFLICT DO NOTHING;
SELECT setval(pg_get_serial_sequence('customer','id'),GREATEST((SELECT max(id) FROM customer),nextval(pg_get_serial_sequence('customer','id'))));
SELECT setval(pg_get_serial_sequence('account','id'),GREATEST((SELECT max(id) FROM account),nextval(pg_get_serial_sequence('account','id'))));
