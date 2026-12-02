import tempfile
import unittest
from pathlib import Path
from simulator import PaymentStore

class PaymentStoreTest(unittest.TestCase):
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
