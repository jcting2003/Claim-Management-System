"""Local external payments stand-in. No access to the claims database."""
import json
import logging
import os
import sqlite3
import uuid
from datetime import datetime, timezone


class PaymentStore:
    def __init__(self, path):
        self.path = path
        with sqlite3.connect(path) as db:
            db.execute('CREATE TABLE IF NOT EXISTS payments (id TEXT PRIMARY KEY, request TEXT NOT NULL, result TEXT NOT NULL)')

    def complete(self, request):
        if not isinstance(request, dict) or request.get('schemaVersion') != 1 or request.get('eventType') != 'PaymentRequested':
            raise ValueError('Unsupported payment request')
        payload = request['payload']
        if not isinstance(payload, dict):
            raise ValueError('Payment payload must be an object')
        required = ('paymentRequestId', 'claimId', 'amount', 'currency', 'recipientRef')
        if any(not isinstance(payload.get(field), str) or not payload[field] for field in required):
            raise ValueError('Missing payment request field')
        canonical = json.dumps(payload, sort_keys=True)
        with sqlite3.connect(self.path) as db:
            db.execute('BEGIN IMMEDIATE')
            existing = db.execute('SELECT request,result FROM payments WHERE id=?', (payload['paymentRequestId'],)).fetchone()
            if existing:
                if existing[0] != canonical:
                    raise ValueError('Conflicting payload for existing payment request')
                return json.loads(existing[1])
            timestamp = datetime.now(timezone.utc).isoformat()
            result = {
                'eventId': str(uuid.uuid4()), 'eventType': 'PaymentCompleted', 'schemaVersion': 1,
                'occurredAt': timestamp, 'correlationId': payload['claimId'],
                'payload': {**payload, 'paymentReference': 'SIM-' + payload['paymentRequestId'], 'completedAt': timestamp},
            }
            db.execute('INSERT INTO payments VALUES(?,?,?)', (payload['paymentRequestId'], canonical, json.dumps(result)))
            return result


def process_record(raw, store, publish):
    """Return only after a result or quarantine record has been durably published."""
    try:
        request = json.loads(raw)
        result = store.complete(request)
    except (KeyError, ValueError, TypeError, UnicodeError) as error:
        publish('payments.requested.v1.DLT', 'invalid', {
            'error': str(error), 'raw': raw.decode('utf-8', errors='replace')})
        return
    publish('payments.completed.v1', result['payload']['paymentRequestId'], result)
    logging.info('Confirmed simulated payment %s', result['payload']['paymentRequestId'])


def main():
    from kafka import KafkaConsumer, KafkaProducer
    logging.basicConfig(level=logging.INFO)
    store = PaymentStore(os.environ.get('PAYMENT_DB', '/data/payments.db'))
    broker = os.environ.get('KAFKA_SERVERS', 'kafka:9092')
    producer = KafkaProducer(bootstrap_servers=broker, acks='all', retries=5,
                             key_serializer=str.encode, value_serializer=lambda value: json.dumps(value).encode())
    consumer = KafkaConsumer('payments.requested.v1', bootstrap_servers=broker,
                             group_id='external-payment-simulator', auto_offset_reset='earliest',
                             enable_auto_commit=False)
    def publish(topic, key, value):
        producer.send(topic, key=key, value=value).get(timeout=20)
    for message in consumer:
        process_record(message.value, store, publish)
        consumer.commit()


if __name__ == '__main__':
    main()
