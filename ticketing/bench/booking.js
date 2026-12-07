// k6 load script for seat-booking strategies. Needs the app running with profiles `dev,benchmark`.
//   SCENARIO=high : 100 users race for the SAME seat, 20 rounds (500ms apart) -> exactly 20 winners expected
//   SCENARIO=low  : 100 users, 1000 seats, disjoint seats per user          -> exactly 1000 winners expected
import http from 'k6/http';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://localhost:8080';
const STRATEGY = __ENV.STRATEGY || 'PESSIMISTIC';
const SCENARIO = __ENV.SCENARIO || 'high';

const USERS = 100;
const SEATS = 1000;
const ROUNDS = 20;
const ROUND_MS = 500;
const PER_USER = SEATS / USERS;

const won = new Counter('won');
const lost = new Counter('lost');
const failed = new Counter('failed');

export const options = {
  scenarios: {
    load: {
      executor: 'per-vu-iterations',
      vus: USERS,
      iterations: SCENARIO === 'high' ? ROUNDS : PER_USER,
      maxDuration: '2m',
    },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  http.put(`${BASE}/admin/strategy?type=${STRATEGY}`);
  const r = http.post(`${BASE}/admin/reset?users=${USERS}&seats=${SEATS}`).json();
  return { first: r.firstSeatId, start: Date.now() + 2000 };
}

export default function (d) {
  const user = __VU; // 1..USERS
  let seat;
  if (SCENARIO === 'high') {
    const wait = d.start + __ITER * ROUND_MS - Date.now();
    if (wait > 0) sleep(wait / 1000); // line all users up on the round boundary
    seat = d.first + __ITER;
  } else {
    seat = d.first + (user - 1) * PER_USER + __ITER;
  }
  const res = http.post(`${BASE}/bookings`, JSON.stringify({ seatId: seat, userId: user }),
    { headers: { 'Content-Type': 'application/json' } });
  if (res.status === 201) won.add(1);
  else if (res.status === 409) lost.add(1);
  else failed.add(1);
}
