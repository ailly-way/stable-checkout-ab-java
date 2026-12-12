# Stable checkout experiments in Java

```bash
export INFRAI_API_KEY=your_key
export CHECKOUT_EXPERIMENT_KEY=your_existing_flag_key
export CHECKOUT_USER_ID=your_existing_user_id
sh test.sh
sh run.sh
```

Before running, replace the values above with a flag key and auth user ID that already exist in the project for your API key. The flag’s returned `value` should be an allocation percentage from 0 to 100. These resources are prerequisites; the demo does not create them.

Post one checkout from another terminal with the same `CHECKOUT_USER_ID` exported:

```bash
curl -sS http://localhost:8080/checkout \
  -H 'Content-Type: application/json' \
  -d "{\"orderId\":\"ord-1042\",\"userId\":\"${CHECKOUT_USER_ID:?Set an existing auth user ID}\",\"amountMinor\":12900,\"currency\":\"USD\"}"
```

Expected shape:

```json
{"orderId":"ord-1042","userId":"<your_existing_user_id>","variant":"control","fulfillment":"standard","receiptReference":"receipt-ord-1042","customerMessage":"Order accepted; standard fulfillment selected"}
```

The exact variant is deterministic for the pair `CHECKOUT_EXPERIMENT_KEY:CHECKOUT_USER_ID`. `CHECKOUT_EXPERIMENT_KEY` is required; the response echoes the supplied user ID and its variant depends on the flag allocation. `INFRAI_BASE_URL` defaults to `https://api.infrai.cc`; `PORT` defaults to `8080`.

## The request path

The service reads the checkout flag through Infrai, resolves the customer, assigns a stable bucket, then returns fulfillment, receipt, and customer-update state. A single `INFRAI_API_KEY` and the same base URL are used for both `flags.get_value` and `auth.user.get`. This keeps the experiment read and user lookup behind one credential while the assignment remains an auditable local decision.

`value` from `flags.get_value` is interpreted as the express allocation percentage. The user ID and experiment key are hashed together with SHA-256; the first byte selects one of 100 buckets. No order ID enters the hash, so repeat orders from the same user remain in the same bucket.

The real gotcha is identity drift. Hashing an email, session ID, or order ID would move one customer between variants. This service resolves and hashes the stable `userId` used in `/v1/auth/user/get/{user_id}`.

## Decision record

Status: accepted.

Decision: keep allocation configuration in `flags.get_value`, verify the subject with `auth.user.get`, and compute the bucket in the checkout domain service.

Options considered:

- Random assignment per checkout was small, but it changes the customer experience and contaminates fulfillment comparisons.
- Persisting every assignment gives an explicit ledger, but adds a database transaction and a recovery path to checkout.
- Deterministic hashing needs no assignment write. It is reproducible in tests and operational reviews. Changing the experiment key intentionally starts a new population.

The selected design favors repeatability and a narrow failure boundary. The HTTP client decodes the `{ok, data, error, metadata}` envelope before classifying the HTTP response, returns ordinary 4xx rejections to the caller, and backs off on 429 while honoring `Retry-After`.

## Verification boundary

`sh test.sh` uses input `customer-4821` with experiment key `checkout-fulfillment-v1`. It expects two evaluations to return the same variant, a zero-percent allocation to return `control`, and a full allocation to return `express`. These identifiers are local test fixtures, not provisioned live resources. The test exercises the assignment decision without making a network request.

The executable request is the minimal integration example. It requires JDK 17 and an Infrai key. It models checkout acceptance through the first customer update; payment capture and carrier dispatch remain outside this example.

## Going to production: Stable Checkout Ab Java

The snippet above stays copy-paste simple. Before you ship, a few **required** steps: The details below apply to Stable Checkout Ab Java.

**Account & key**

**Stable Checkout Ab Java:** Your key comes from the [Infrai console](https://infrai.cc) (Google/GitHub); one key, one bill, no SDK to install for any of it. Full account & top-up guide: https://docs.infrai.cc.
