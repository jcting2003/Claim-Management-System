import tempfile
import unittest
from pathlib import Path
from simulator import PaymentStore

class PaymentStoreTest(unittest.TestCase):
    def test_poison_records_are_quarantined_and_do_not_block_the_next_record(self):
        import simulator
        with tempfile.TemporaryDirectory() as folder:
            store = PaymentStore(str(Path(folder) / 'payments.db'))
            emitted = []
            def publish(topic, key, value): emitted.append((topic, key, value))
            simulator.process_record(b'{bad json', store, publish)
            simulator.process_record(b'[]', store, publish)
            request = {'schemaVersion': 1, 'eventType': 'PaymentRequested', 'payload': {
                'paymentRequestId': 'request-2', 'claimId': 'claim-2',
                'amount': '100.00', 'currency': 'THB', 'recipientRef': 'demo-2'}}
            import json
            simulator.process_record(json.dumps(request).encode(), store, publish)
            self.assertEqual(['payments.requested.v1.DLT', 'payments.requested.v1.DLT', 'payments.completed.v1'], [record[0] for record in emitted])

    def test_restart_and_duplicate_request_reuse_result(self):
        with tempfile.TemporaryDirectory() as folder:
            path = str(Path(folder) / 'payments.db')
            request = {'schemaVersion': 1, 'eventType': 'PaymentRequested', 'payload': {
                'paymentRequestId': 'request-1', 'claimId': 'claim-1',
                'amount': '100.00', 'currency': 'THB', 'recipientRef': 'demo-1'}}
            first = PaymentStore(path).complete(request)
            self.assertEqual(first, PaymentStore(path).complete(request))
            self.assertEqual('PaymentCompleted', first['eventType'])
            request['payload']['amount'] = '999.00'
            with self.assertRaises(ValueError):
                PaymentStore(path).complete(request)

if __name__ == '__main__':
    unittest.main()
