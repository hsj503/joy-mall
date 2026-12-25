"""Bounded multi-member probe; no automatic service/config/data cleanup.

Uses a private fixture JSON containing real test-member login tokens and dedicated
activity IDs. Tokens/passwords are never copied to results. Concurrency is a client
thread ceiling, not a claim that all threads stay busy or that this finds capacity.
"""
import argparse
import concurrent.futures
import datetime
import json
import threading
import time
from pathlib import Path

from common.http_client import PerfHttpClient
from common.metrics import summarize


def batch(name, count, concurrency, invoke, out, meta):
    local = threading.local()
    def task(index):
        if not hasattr(local, 'client'):
            local.client = PerfHttpClient(meta['base_url'], timeout_s=8, pool_size=1)
        return invoke(local.client, index)
    started_at = datetime.datetime.now(datetime.timezone.utc).isoformat()
    start = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=concurrency) as pool:
        records = list(pool.map(task, range(count)))
    elapsed = time.perf_counter() - start
    result = {'meta': dict(meta, name=name, concurrency=concurrency,
                          started_at_utc=started_at, request_count=count,
                          workload='finite batch; includes client queue/drain time'),
              'elapsed_s': elapsed, 'summary': summarize(records, elapsed), 'records': records}
    out.mkdir(parents=True, exist_ok=True)
    (out / (name + '.json')).write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(name, json.dumps(result['summary'], ensure_ascii=False), flush=True)
    if any(r['bucket'] in ('system_error', 'http_error', 'other_biz_failure') for r in records):
        raise RuntimeError('Unexpected errors; stop before increasing concurrency; inspect raw records')
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--fixtures', required=True, help='Private JSON, outside repository')
    p.add_argument('--out', required=True)
    p.add_argument('--scenario', choices=['seckill', 'chat'], required=True)
    args = p.parse_args()
    state = json.loads(Path(args.fixtures).read_text(encoding='utf-8'))
    members = state['members']; out = Path(args.out)
    prefix = 'seckill_' if args.scenario == 'seckill' else 'chat_mock_'
    if out.exists() and any(out.glob(prefix + '*.json')):
        raise SystemExit('Existing results: use a new output directory and fresh activities; do not overwrite evidence')
    for activity in state['activities']:
        concurrency = activity['concurrency']
        if args.scenario == 'seckill':
            for phase in ['unique', 'repeat']:
                def invoke(client, index):
                    m = members[index]
                    client.default_headers = {'X-Member-Id': str(m['id'])}
                    return client.request('POST', '/portal/seckill/order',
                        params={'activityId': activity['id']}, token=m['token'],
                        marker=f"{phase}:member:{m['id']}")
                batch(f'seckill_c{concurrency}_{phase}', len(members), concurrency, invoke, out,
                      {'base_url': 'http://127.0.0.1:8085', 'activity_id': activity['id'],
                       'stock': activity['stock'], 'close_ttl_ms': 10000,
                       'rate_limit': '100/60s per X-Member-Id; real fixture member ID',
                       'idempotency': 'default server token; no override'})
        else:
            def invoke(client, index):
                m = members[index]
                client.default_headers = {'X-Member-Id': str(m['id'])}
                return client.request('POST', '/ai/chat',
                    json_body={'question': '2000元以内的拍照手机', 'memberId': m['id'], 'topN': 3},
                    marker=f"member:{m['id']}")
            batch(f'chat_mock_c{concurrency}', len(members), concurrency, invoke, out,
                  {'base_url': 'http://127.0.0.1:8083', 'mock_mode': True,
                   'rate_limit': '10/60s per X-Member-Id; real fixture member ID',
                   'session_policy': 'new session per request'})


if __name__ == '__main__':
    main()
