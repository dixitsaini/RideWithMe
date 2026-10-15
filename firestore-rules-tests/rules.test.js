/**
 * Firestore Security Rules — Brick 5 verification matrix (11 cases)
 * plus Brick 6 active-ride lifecycle matrix (cases 12–16)
 * plus Brick 7 live-location matrix (cases 17–22).
 *
 * Runs against the LOCAL Firestore emulator only (firebase emulators:exec,
 * project id demo-rider-rules-test — the demo- prefix is hard-rejected by
 * production Firebase endpoints, so this suite cannot touch real data).
 *
 * Loads the repository's actual ../firestore.rules. Fixtures are seeded
 * through the privileged test setup (withSecurityRulesDisabled), never
 * through the client permissions under evaluation.
 *
 * Case numbering matches docs/VERIFICATION_RESULTS_BRICK5.md §4 (1–11),
 * docs/VERIFICATION_RESULTS_BRICK6.md §4 (12–16), and
 * docs/VERIFICATION_RESULTS_BRICK7.md §4 (17–22).
 */
'use strict';

const { describe, it, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');
const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  limit,
  getDocs,
  writeBatch,
  runTransaction,
  Timestamp,
  serverTimestamp,
} = require('firebase/firestore');

const RULES_PATH = path.join(__dirname, '..', 'firestore.rules');

const ALICE = 'alice'; // owner of g1/g4/g5/g6/g8
const BOB = 'bob'; // MEMBER of g1, g5
const CAROL = 'carol'; // owner of g2; non-member of g1/g4/g5/g6/g8

const NOW = Timestamp.now();
const FUTURE = Timestamp.fromMillis(Date.now() + 7 * 24 * 3600 * 1000);
const PAST = Timestamp.fromMillis(Date.now() - 3600 * 1000);

const memberDocId = (gid, uid) => `${gid}_${uid}`;

const groupData = (name, ownerUid) => ({ name, ownerUid, createdAt: NOW });
const memberData = (gid, uid, role, opts = {}) => ({
  groupId: gid,
  uid,
  role,
  displayName: opts.displayName ?? null,
  joinedAt: opts.joinedAt ?? NOW,
  joinedViaCode: opts.joinedViaCode ?? null,
});
const invitationData = (gid, groupName, invitedByUid, opts = {}) => ({
  groupId: gid,
  groupName,
  invitedByUid,
  invitedByName: opts.invitedByName ?? 'Alice',
  status: opts.status ?? 'PENDING',
  createdAt: opts.createdAt ?? NOW,
  expiresAt: opts.expiresAt ?? FUTURE,
  redeemedBy: opts.redeemedBy ?? null,
});
// Brick 6: active-ride document shape (activeRides/{groupId}).
const rideData = (gid, startedBy, opts = {}) => ({
  groupId: gid,
  startedBy,
  startedByName: opts.startedByName ?? null,
  startedAt: opts.startedAt ?? NOW,
});
// Brick 7: location document shape (activeRides/{groupId}/locations/{uid}).
// `updatedAt` must be request.time on the wire (serverTimestamp); fixtures
// that need a specific age seed an explicit Timestamp instead.
const locationData = (uid, opts = {}) => ({
  uid,
  latitude: opts.latitude ?? 37.7749,
  longitude: opts.longitude ?? -122.4194,
  accuracyMeters: opts.accuracyMeters ?? 8.5,
  updatedAt: opts.updatedAt ?? serverTimestamp(),
  rideStartedAt: opts.rideStartedAt ?? NOW,
});

let testEnv;

function testCase(n, name, fn) {
  it(`Case ${n}: ${name}`, async () => {
    try {
      await fn();
      console.log(`CASE ${n} — PASS: ${name}`);
    } catch (e) {
      console.error(`CASE ${n} — FAIL: ${name}`);
      console.error(e && e.message ? e.message : e);
      throw e;
    }
  });
}

const dbFor = (uid) =>
  uid === null ? testEnv.unauthenticatedContext().firestore() : testEnv.authenticatedContext(uid).firestore();

async function privileged(fn) {
  return testEnv.withSecurityRulesDisabled(async (ctx) => fn(ctx.firestore()));
}

async function seedFixtures(db) {
  const writes = [
    // base groups
    ['groups', 'g1', groupData('Sunday Ride', ALICE)],
    ['groups', 'g4', groupData('April Hills', ALICE)],
    ['groups', 'g5', groupData('May Valley', ALICE)],
    ['groups', 'g6', groupData('June Coast', ALICE)],
    ['groups', 'g8', groupData('August Loop', ALICE)],
    ['groups', 'g9', groupData('Budget Run', ALICE)],
    // brick 6 ride groups
    ['groups', 'g20', groupData('Ride Read Scoping', ALICE)],
    ['groups', 'g21', groupData('Ride Start Once', ALICE)],
    ['groups', 'g22', groupData('Ride End Lifecycle', ALICE)],
    // brick 7 live-location groups
    ['groups', 'g30', groupData('Live Publish', ALICE)],
    ['groups', 'g31', groupData('Live Read Scoping', ALICE)],
    ['groups', 'g32', groupData('Live Rate Limit', ALICE)],
    ['groups', 'g33', groupData('Live Ride End', ALICE)],
    ['groups', 'g34', groupData('Live Generations', ALICE)],
    ['groups', 'g35', groupData('Live Restart Generation', ALICE)],
    // base memberships
    ['members', memberDocId('g1', ALICE), memberData('g1', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g1', BOB), memberData('g1', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g4', ALICE), memberData('g4', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g5', ALICE), memberData('g5', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g5', BOB), memberData('g5', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g6', ALICE), memberData('g6', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g8', ALICE), memberData('g8', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g9', ALICE), memberData('g9', ALICE, 'OWNER', { displayName: 'Alice' })],
    // brick 6 ride memberships
    ['members', memberDocId('g20', ALICE), memberData('g20', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g20', BOB), memberData('g20', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g21', ALICE), memberData('g21', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g21', BOB), memberData('g21', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g22', ALICE), memberData('g22', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g22', BOB), memberData('g22', BOB, 'MEMBER', { displayName: 'Bob' })],
    // brick 7 live-location memberships
    ['members', memberDocId('g30', ALICE), memberData('g30', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g30', BOB), memberData('g30', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g31', ALICE), memberData('g31', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g31', BOB), memberData('g31', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g32', ALICE), memberData('g32', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g32', BOB), memberData('g32', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g33', ALICE), memberData('g33', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g33', BOB), memberData('g33', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g34', ALICE), memberData('g34', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g34', BOB), memberData('g34', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g35', ALICE), memberData('g35', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g35', BOB), memberData('g35', BOB, 'MEMBER', { displayName: 'Bob' })],
    // invitations used across cases
    ['invitations', 'CODEACTIVE01', invitationData('g1', 'Sunday Ride', ALICE)],
    ['invitations', 'CODEG4OK0001', invitationData('g4', 'April Hills', ALICE)],
    ['invitations', 'CODEG4ACC001', invitationData('g4', 'April Hills', ALICE, { status: 'ACCEPTED', redeemedBy: BOB })],
    ['invitations', 'CODEG4REV001', invitationData('g4', 'April Hills', ALICE, { status: 'REVOKED' })],
    ['invitations', 'CODEG4EXP001', invitationData('g4', 'April Hills', ALICE, { expiresAt: PAST })],
    ['invitations', 'CODEG4PART1', invitationData('g4', 'April Hills', ALICE)],
    ['invitations', 'CODEG4PART2', invitationData('g4', 'April Hills', ALICE)],
    ['invitations', 'CODEG4BURN1', invitationData('g4', 'April Hills', ALICE)],
    ['invitations', 'CODEG4BURN2', invitationData('g4', 'April Hills', ALICE)],
    ['invitations', 'CODEG6REVOK1', invitationData('g6', 'June Coast', ALICE)],
    ['invitations', 'CODEG6REVOK2', invitationData('g6', 'June Coast', ALICE)],
    ['invitations', 'CODEG6REVOK3', invitationData('g6', 'June Coast', ALICE, { status: 'ACCEPTED', redeemedBy: BOB })],
    ['invitations', 'CODEG6STRET1', invitationData('g6', 'June Coast', ALICE)],
    ['invitations', 'CODEG6RENAME', invitationData('g6', 'June Coast', ALICE)],
    ['invitations', 'CODEG9BUDGET1', invitationData('g9', 'Budget Run', ALICE)],
  ];
  for (const [coll, id, data] of writes) {
    await setDoc(doc(db, coll, id), data);
  }
}

/**
 * App-shaped redeem transaction (mirrors FirebaseInvitationRepository):
 * membership pre-checked by QUERY outside the transaction (never a direct
 * get — a missing member doc must read as "not a member", not a rule
 * denial), then one transaction that re-reads the invitation and commits
 * the invitation flip + membership atomically. No client policy re-checks:
 * the SECURITY RULES alone decide, including for replay attempts.
 */
function redeemTransaction(db, code, gid, uid) {
  return runTransaction(db, async (tx) => {
    const invRef = doc(db, 'invitations', code);
    await tx.get(invRef);
    tx.update(invRef, { status: 'ACCEPTED', redeemedBy: uid });
    tx.set(doc(db, 'members', memberDocId(gid, uid)), memberData(gid, uid, 'MEMBER', { displayName: 'Carol', joinedViaCode: code }));
  });
}

/** Raw (rules-only, no client policy) redeem-shaped batch — what a malicious client would send. */
function redeemBatch(db, code, gid, uid, memberOverrides = {}, invOverrides = {}) {
  const b = writeBatch(db);
  b.update(doc(db, 'invitations', code), { status: 'ACCEPTED', redeemedBy: uid, ...invOverrides });
  b.set(doc(db, 'members', memberDocId(gid, uid)), memberData(gid, uid, 'MEMBER', { displayName: 'Carol', joinedViaCode: code, ...memberOverrides }));
  return b.commit();
}

/**
 * App-shaped start transaction (mirrors FirebaseRideRepository.startRide):
 * read the document; if it exists, return it without writing (idempotent
 * retry); only if absent, create it. No client policy re-checks — the
 * SECURITY RULES alone decide authorization.
 */
function startRideTransaction(db, gid, uid, startedByName = null) {
  return runTransaction(db, async (tx) => {
    const ref = doc(db, 'activeRides', gid);
    const snap = await tx.get(ref);
    if (snap.exists()) {
      return { created: false, data: snap.data() };
    }
    tx.set(ref, rideData(gid, uid, { startedByName }));
    return { created: true, data: rideData(gid, uid, { startedByName }) };
  });
}

/**
 * App-shaped end transaction (mirrors FirebaseRideRepository.endRide):
 * read the document; delete only when it exists; already-absent is an
 * idempotent no-op with no destructive write.
 */
function endRideTransaction(db, gid) {
  return runTransaction(db, async (tx) => {
    const ref = doc(db, 'activeRides', gid);
    const snap = await tx.get(ref);
    if (!snap.exists()) {
      return { ended: null };
    }
    tx.delete(ref);
    return { ended: snap.data() };
  });
}

before(async () => {
  const host = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080';
  const [h, p] = host.split(':');
  testEnv = await initializeTestEnvironment({
    projectId: 'demo-rider-rules-test',
    firestore: {
      rules: fs.readFileSync(RULES_PATH, 'utf8'),
      host: h,
      port: Number(p),
    },
  });
  await testEnv.clearFirestore();
  await privileged(seedFixtures);
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

describe('Brick 5 Firestore Security Rules — 11-case matrix', () => {
  // ------------------------------------------------------------------ Case 1
  testCase(1, 'Read scoping: groups/members member-only, no list enumeration', async () => {
    // non-member cannot read a group
    await assertFails(getDoc(doc(dbFor(CAROL), 'groups', 'g1')));
    // member can read a group
    await assertSucceeds(getDoc(doc(dbFor(BOB), 'groups', 'g1')));
    // owner can read a group
    await assertSucceeds(getDoc(doc(dbFor(ALICE), 'groups', 'g1')));
    // group list is denied for everyone (no wildcard enumeration)
    await assertFails(getDocs(collection(dbFor(ALICE), 'groups')));
    await assertFails(getDocs(collection(dbFor(BOB), 'groups')));
    await assertFails(getDocs(collection(dbFor(CAROL), 'groups')));
    // unauthenticated reads denied
    await assertFails(getDoc(doc(dbFor(null), 'groups', 'g1')));
    await assertFails(getDoc(doc(dbFor(null), 'members', memberDocId('g1', ALICE))));

    // members: non-member cannot read or list
    await assertFails(getDoc(doc(dbFor(CAROL), 'members', memberDocId('g1', ALICE))));
    await assertFails(getDocs(query(collection(dbFor(CAROL), 'members'), where('groupId', '==', 'g1'))));
    // members: fellow member can read + list by group and by own uid
    await assertSucceeds(getDoc(doc(dbFor(BOB), 'members', memberDocId('g1', ALICE))));
    await assertSucceeds(getDocs(query(collection(dbFor(BOB), 'members'), where('groupId', '==', 'g1'))));
    await assertSucceeds(getDocs(query(collection(dbFor(BOB), 'members'), where('uid', '==', BOB))));
    // members: owner can list own group's members
    await assertSucceeds(getDocs(query(collection(dbFor(ALICE), 'members'), where('groupId', '==', 'g1'))));
  });

  // ------------------------------------------------------------------ Case 2
  testCase(2, 'Group create validation; update/delete denied', async () => {
    const alice = dbFor(ALICE);
    // valid create
    await assertSucceeds(setDoc(doc(alice, 'groups', 't2ok'), groupData('Valid Name', ALICE)));
    // ownerUid must equal caller
    await assertFails(setDoc(doc(alice, 'groups', 't2badowner'), groupData('Valid Name', CAROL)));
    // extra key rejected
    await assertFails(
      setDoc(doc(alice, 'groups', 't2extra'), { ...groupData('Valid Name', ALICE), owner: 'x' }),
    );
    // empty and oversized names rejected
    await assertFails(setDoc(doc(alice, 'groups', 't2empty'), groupData('', ALICE)));
    await assertFails(setDoc(doc(alice, 'groups', 't2long'), groupData('x'.repeat(51), ALICE)));
    // unauthenticated create denied
    await assertFails(setDoc(doc(dbFor(null), 'groups', 't2anon'), groupData('Valid Name', ALICE)));
    // update and delete always denied
    await assertFails(updateDoc(doc(alice, 'groups', 'g1'), { name: 'Renamed' }));
    await assertFails(deleteDoc(doc(alice, 'groups', 'g1')));
  });

  // ------------------------------------------------------------------ Case 3
  testCase(3, 'Founding-owner batch coupling (Branch A)', async () => {
    const alice = dbFor(ALICE);
    const bob = dbFor(BOB);
    const carol = dbFor(CAROL);
    // allowed: group + OWNER membership in one batch
    const ok = writeBatch(alice);
    ok.set(doc(alice, 'groups', 't3a'), groupData('T3 Group', ALICE));
    ok.set(doc(alice, 'members', memberDocId('t3a', ALICE)), memberData('t3a', ALICE, 'OWNER'));
    await assertSucceeds(ok.commit());

    // denied: batch claiming another user's (victim-owned) group id
    const steal = writeBatch(bob);
    steal.set(doc(bob, 'groups', 't3b'), groupData('T3 B', ALICE)); // group rule: ownerUid != caller
    steal.set(doc(bob, 'members', memberDocId('t3b', BOB)), memberData('t3b', BOB, 'OWNER')); // Branch A: getAfter ownerUid != caller
    await assertFails(steal.commit());

    // denied: OWNER membership without its group created in the same batch
    await assertFails(
      setDoc(
        doc(alice, 'members', memberDocId('t3c', ALICE)),
        memberData('t3c', ALICE, 'OWNER'),
      ),
    );

    // denied: MEMBER branch pointing at an invitation for a different group
    const wrongGroup = writeBatch(carol);
    wrongGroup.set(doc(carol, 'groups', 't3d'), groupData('T3 D', CAROL));
    wrongGroup.set(
      doc(carol, 'members', memberDocId('t3d', CAROL)),
      memberData('t3d', CAROL, 'MEMBER', { joinedViaCode: 'CODEACTIVE01' }), // invitation belongs to g1
    );
    await assertFails(wrongGroup.commit());

    // denied: no role escalation to MEMBER without an invitation code
    await assertFails(
      setDoc(
        doc(bob, 'members', memberDocId('t3e', BOB)),
        memberData('t3e', BOB, 'MEMBER', { joinedViaCode: null }),
      ),
    );
  });

  // ------------------------------------------------------------------ Case 4
  testCase(4, 'Invited-member batch (Branch B); single-use preconditions', async () => {
    const bob = dbFor(BOB);
    // allowed: app-shaped transaction — invitation PENDING→ACCEPTED + membership in one request
    await assertSucceeds(redeemTransaction(dbFor(CAROL), 'CODEG4OK0001', 'g4', CAROL));

    // All denial attempts below are performed by BOB, who is NOT yet a
    // member of g4, so each member write is a genuine create and the denial
    // comes from the Branch B / invitation rules — not from update-deny.

    // denied: unknown code
    const unknown = writeBatch(bob);
    unknown.update(doc(bob, 'invitations', 'CODEZZZZZZZZZ'), { status: 'ACCEPTED', redeemedBy: BOB });
    unknown.set(doc(bob, 'members', memberDocId('g4', BOB)), memberData('g4', BOB, 'MEMBER', { joinedViaCode: 'CODEZZZZZZZZZ' }));
    await assertFails(unknown.commit());

    // denied: already-ACCEPTED invitation (pre-state is not PENDING)
    await assertFails(redeemBatch(bob, 'CODEG4ACC001', 'g4', BOB));

    // denied: REVOKED invitation
    await assertFails(redeemBatch(bob, 'CODEG4REV001', 'g4', BOB));

    // denied: expired invitation (expiresAt in the past)
    await assertFails(redeemBatch(bob, 'CODEG4EXP001', 'g4', BOB));

    // denied: membership created without the invitation flip (partial write)
    await assertFails(
      setDoc(
        doc(bob, 'members', memberDocId('g4', BOB)),
        memberData('g4', BOB, 'MEMBER', { joinedViaCode: 'CODEG4PART1' }),
      ),
    );

    // denied: invitation flipped without the membership (partial write)
    const invOnly = writeBatch(bob);
    invOnly.update(doc(bob, 'invitations', 'CODEG4PART2'), { status: 'ACCEPTED', redeemedBy: BOB });
    await assertFails(invOnly.commit());

    // denied: batch flipping TWO pending codes while creating only ONE
    // membership — only the invitation recorded in the membership
    // (joinedViaCode) may flip in the same request (ADR-012: "member's
    // getAfter() exists with the same joinedViaCode").
    const burn = writeBatch(bob);
    burn.update(doc(bob, 'invitations', 'CODEG4BURN1'), { status: 'ACCEPTED', redeemedBy: BOB });
    burn.update(doc(bob, 'invitations', 'CODEG4BURN2'), { status: 'ACCEPTED', redeemedBy: BOB });
    burn.set(
      doc(bob, 'members', memberDocId('g4', BOB)),
      memberData('g4', BOB, 'MEMBER', { joinedViaCode: 'CODEG4BURN1' }),
    );
    await assertFails(burn.commit());
  });

  // ------------------------------------------------------------------ Case 5
  testCase(5, 'Replay: second redeem of an accepted code is denied', async () => {
    // CODEG4OK0001 was consumed in case 4 (status ACCEPTED, g4_carol exists).
    // Replay the exact redeem batch — bypassing client policy, rules alone must deny.
    await assertFails(redeemBatch(dbFor(CAROL), 'CODEG4OK0001', 'g4', CAROL));
    // And a bare invitation re-update of the consumed code is denied (not PENDING).
    await assertFails(
      updateDoc(doc(dbFor(CAROL), 'invitations', 'CODEG4OK0001'), { status: 'ACCEPTED', redeemedBy: CAROL }),
    );
    // App-shaped transaction replay is denied too (rules reject the commit).
    await assertFails(redeemTransaction(dbFor(CAROL), 'CODEG4OK0001', 'g4', CAROL));
  });

  // ------------------------------------------------------------------ Case 6
  testCase(6, 'Leave: own membership deletable; owner and others denied', async () => {
    // denied: owner cannot leave
    await assertFails(deleteDoc(doc(dbFor(ALICE), 'members', memberDocId('g5', ALICE))));
    // denied: deleting someone else's membership
    await assertFails(deleteDoc(doc(dbFor(BOB), 'members', memberDocId('g6', ALICE))));
    // denied: unauthenticated
    await assertFails(deleteDoc(doc(dbFor(null), 'members', memberDocId('g5', BOB))));
    // allowed: plain member leaves their own membership (last, mutates state)
    await assertSucceeds(deleteDoc(doc(dbFor(BOB), 'members', memberDocId('g5', BOB))));
    // after leaving, the ex-member loses group read access
    await assertFails(getDoc(doc(dbFor(BOB), 'groups', 'g5')));
  });

  // ------------------------------------------------------------------ Case 7
  testCase(7, 'Invitation create: owner-only with snapshot and expiry checks', async () => {
    const alice = dbFor(ALICE);
    // allowed: owner mints, matching groupName snapshot, expiry in the future
    await assertSucceeds(
      setDoc(
        doc(alice, 'invitations', 'CODEMINTOK01'),
        invitationData('g8', 'August Loop', ALICE, { expiresAt: FUTURE }),
      ),
    );
    // denied: non-owner member of the group
    await assertFails(
      setDoc(
        doc(dbFor(BOB), 'invitations', 'CODEMINTBAD1'),
        invitationData('g1', 'Sunday Ride', BOB),
      ),
    );
    // denied: non-member stranger
    await assertFails(
      setDoc(
        doc(dbFor(CAROL), 'invitations', 'CODEMINTBAD2'),
        invitationData('g1', 'Sunday Ride', CAROL),
      ),
    );
    // denied: mutated group-name snapshot
    await assertFails(
      setDoc(
        doc(alice, 'invitations', 'CODEMINTBAD3'),
        invitationData('g8', 'Not The Real Name', ALICE),
      ),
    );
    // denied: expiry not after createdAt
    await assertFails(
      setDoc(
        doc(alice, 'invitations', 'CODEMINTBAD4'),
        invitationData('g8', 'August Loop', ALICE, { createdAt: FUTURE, expiresAt: FUTURE }),
      ),
    );
    // denied: wrong initial status / missing redeemedBy null / extra key
    await assertFails(
      setDoc(
        doc(alice, 'invitations', 'CODEMINTBAD5'),
        invitationData('g8', 'August Loop', ALICE, { status: 'ACCEPTED' }),
      ),
    );
    await assertFails(
      setDoc(doc(alice, 'invitations', 'CODEMINTBAD6'), {
        ...invitationData('g8', 'August Loop', ALICE),
        redeemedBy: CAROL,
      }),
    );
    await assertFails(
      setDoc(doc(alice, 'invitations', 'CODEMINTBAD7'), {
        ...invitationData('g8', 'August Loop', ALICE),
        note: 'x',
      }),
    );
    // denied: unauthenticated
    await assertFails(
      setDoc(
        doc(dbFor(null), 'invitations', 'CODEMINTBAD8'),
        invitationData('g8', 'August Loop', ALICE),
      ),
    );
  });

  // ------------------------------------------------------------------ Case 8
  testCase(8, 'Invitation update: redeem/revoke field immutability', async () => {
    const carol = dbFor(CAROL);
    const alice = dbFor(ALICE);

    // denied: redeem shape alone, without the membership in the same request
    await assertFails(
      updateDoc(doc(carol, 'invitations', 'CODEG6STRET1'), { status: 'ACCEPTED', redeemedBy: CAROL }),
    );

    // denied: redeem that stretches expiresAt, even with the membership
    await assertFails(
      redeemBatch(carol, 'CODEG6STRET1', 'g6', CAROL, {}, { expiresAt: Timestamp.fromMillis(Date.now() + 365 * 24 * 3600 * 1000) }),
    );

    // denied: redeem that rewrites the groupName snapshot, even with the membership
    await assertFails(
      redeemBatch(carol, 'CODEG6RENAME', 'g6', CAROL, {}, { groupName: 'Something Else' }),
    );

    // denied: redeem claiming another user as redeemedBy
    const spoof = writeBatch(carol);
    spoof.update(doc(carol, 'invitations', 'CODEG6REVOK2'), { status: 'ACCEPTED', redeemedBy: ALICE });
    spoof.set(
      doc(carol, 'members', memberDocId('g6', CAROL)),
      memberData('g6', CAROL, 'MEMBER', { joinedViaCode: 'CODEG6REVOK2' }),
    );
    await assertFails(spoof.commit());

    // allowed: owner revokes a still-pending code
    await assertSucceeds(
      updateDoc(doc(alice, 'invitations', 'CODEG6REVOK1'), { status: 'REVOKED' }),
    );
    // denied: non-owner revoke
    await assertFails(
      updateDoc(doc(dbFor(BOB), 'invitations', 'CODEG6REVOK2'), { status: 'REVOKED' }),
    );
    // denied: revoke of an already-accepted code
    await assertFails(
      updateDoc(doc(alice, 'invitations', 'CODEG6REVOK3'), { status: 'REVOKED' }),
    );
    // denied: revoke that also mutates an immutable field
    await assertFails(
      updateDoc(doc(alice, 'invitations', 'CODEG6REVOK2'), {
        status: 'REVOKED',
        expiresAt: Timestamp.fromMillis(Date.now() + 30 * 24 * 3600 * 1000), // != seeded expiry
      }),
    );
    // denied: invitation delete is never allowed
    await assertFails(deleteDoc(doc(alice, 'invitations', 'CODEG6REVOK1')));
  });

  // ------------------------------------------------------------------ Case 9
  testCase(9, 'Invitation read: code-holder get; owner-only list', async () => {
    // any signed-in holder of the code may read it (preview step)
    await assertSucceeds(getDoc(doc(dbFor(BOB), 'invitations', 'CODEACTIVE01')));
    // unauthenticated may not
    await assertFails(getDoc(doc(dbFor(null), 'invitations', 'CODEACTIVE01')));
    // nonexistent code by a signed-in user reads as "not found", not denied
    const missing = await getDoc(doc(dbFor(BOB), 'invitations', 'CODENOTEXIST1'));
    assert.equal(missing.exists(), false);
    // list scoped to the owner's own group
    await assertSucceeds(getDocs(query(collection(dbFor(ALICE), 'invitations'), where('groupId', '==', 'g1'))));
    await assertFails(getDocs(query(collection(dbFor(BOB), 'invitations'), where('groupId', '==', 'g1'))));
    await assertFails(getDocs(query(collection(dbFor(null), 'invitations'), where('groupId', '==', 'g1'))));
    // unfiltered list is denied even for the owner
    await assertFails(getDocs(collection(dbFor(ALICE), 'invitations')));
  });

  // ------------------------------------------------------------------ Case 10
  testCase(10, 'Brick 4 regression: users/{uid} profile rules unchanged', async () => {
    const alice = dbFor(ALICE);
    const profile = { uid: ALICE, displayName: 'Alice', createdAt: NOW, updatedAt: NOW };
    // owner of the profile: create, read, update
    await assertSucceeds(setDoc(doc(alice, 'users', ALICE), profile));
    await assertSucceeds(getDoc(doc(alice, 'users', ALICE)));
    await assertSucceeds(
      updateDoc(doc(alice, 'users', ALICE), { ...profile, displayName: 'Alice A', updatedAt: FUTURE }),
    );
    // create with a different uid than the caller is denied
    await assertFails(setDoc(doc(dbFor(BOB), 'users', ALICE), profile));
    // others cannot read or update; nobody can delete
    await assertFails(getDoc(doc(dbFor(CAROL), 'users', ALICE)));
    await assertFails(updateDoc(doc(dbFor(CAROL), 'users', ALICE), { displayName: 'Evil' }));
    await assertFails(deleteDoc(doc(dbFor(CAROL), 'users', ALICE)));
    await assertFails(deleteDoc(doc(alice, 'users', ALICE)));
    // createdAt is immutable; extra keys are rejected
    await assertFails(updateDoc(doc(alice, 'users', ALICE), { ...profile, createdAt: FUTURE }));
    await assertFails(setDoc(doc(alice, 'users', 't10extra'), { ...profile, isAdmin: true }));
    // unauthenticated and list access denied
    await assertFails(getDoc(doc(dbFor(null), 'users', ALICE)));
    await assertFails(getDocs(collection(dbFor(ALICE), 'users')));
  });

  // ------------------------------------------------------------------ Case 11
  testCase(11, 'Budget: worst-case operations stay within access-call limits', async () => {
    // The emulator enforces Firestore's access-call budget (10 per single
    // operation, 20 per batch/transaction) and rejects over-budget requests
    // with permission-denied. These are the statically worst cases counted
    // in ADR-012 (redeem batch ≈ 9+2 ≤ 20; mint = isOwner exists+get + group
    // get, cached same-path); succeeding here is runtime evidence of the
    // budget. Static worst-case count: member Branch B (exists groups [1] +
    // get invitation [1, cached x3] + request field reads) + invitation
    // redeem (getAfter member [1]) + transaction pre-reads are document
    // reads, not rules access calls.
    await assertSucceeds(redeemTransaction(dbFor(CAROL), 'CODEG9BUDGET1', 'g9', CAROL));
    await assertSucceeds(
      setDoc(
        doc(dbFor(ALICE), 'invitations', 'CODEMINTBUD1'),
        invitationData('g8', 'August Loop', ALICE),
      ),
    );
    // heaviest allowed read shape: member list-by-group + group get
    await assertSucceeds(getDocs(query(collection(dbFor(ALICE), 'members'), where('groupId', '==', 'g6'))));
    await assertSucceeds(getDoc(doc(dbFor(ALICE), 'groups', 'g6')));
  });
});

describe('Brick 6 Firestore Security Rules — active-ride cases 12–16', () => {
  // ------------------------------------------------------------------ Case 12
  testCase(12, 'Ride read scoping: members only, no list enumeration, missing reads as none', async () => {
    // Seed the g20 ride through the privileged setup, never through the
    // permissions under evaluation.
    await privileged(async (db) => {
      await setDoc(doc(db, 'activeRides', 'g20'), rideData('g20', ALICE, { startedByName: 'Alice' }));
    });
    // member (non-starter) can read the group's active ride
    await assertSucceeds(getDoc(doc(dbFor(BOB), 'activeRides', 'g20')));
    // starter/owner can read it
    await assertSucceeds(getDoc(doc(dbFor(ALICE), 'activeRides', 'g20')));
    // non-member cannot read it
    await assertFails(getDoc(doc(dbFor(CAROL), 'activeRides', 'g20')));
    // unauthenticated cannot read it
    await assertFails(getDoc(doc(dbFor(null), 'activeRides', 'g20')));
    // collection listing is denied for everyone (no wildcard enumeration)
    await assertFails(getDocs(collection(dbFor(ALICE), 'activeRides')));
    await assertFails(getDocs(collection(dbFor(BOB), 'activeRides')));
    await assertFails(getDocs(collection(dbFor(CAROL), 'activeRides')));
    // a member reading a nonexistent ride document gets "not found", not a
    // denial — g21 is a real group BOB belongs to (case 13 has not started
    // its ride yet), so the isMember check passes and Firestore returns a
    // missing snapshot rather than a permission error.
    const missing = await getDoc(doc(dbFor(BOB), 'activeRides', 'g21'));
    assert.equal(missing.exists(), false);
  });

  // ------------------------------------------------------------------ Case 13
  testCase(13, 'Ride start validation: valid member create; forged/invalid/non-member denied', async () => {
    const bob = dbFor(BOB);
    // All invalid attempts happen while g21 has NO ride, so each is a real
    // create attempt and the denial comes from the create rule itself.
    // denied: forged startedBy (caller is BOB, field claims ALICE)
    await assertFails(setDoc(doc(bob, 'activeRides', 'g21'), rideData('g21', ALICE)));
    // denied: forged startedBy claiming the caller's own uid via a spoofed name is fine,
    // but claiming CAROL is not the caller
    await assertFails(setDoc(doc(bob, 'activeRides', 'g21'), rideData('g21', CAROL)));
    // denied: extra key beyond the agreed schema
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g21'), { ...rideData('g21', BOB), status: 'ACTIVE' }),
    );
    // denied: groupId field disagrees with the document id
    await assertFails(setDoc(doc(bob, 'activeRides', 'g21'), rideData('g20', BOB)));
    // denied: startedAt is not a timestamp
    await assertFails(setDoc(doc(bob, 'activeRides', 'g21'), { ...rideData('g21', BOB), startedAt: 'now' }));
    // denied: startedBy missing entirely
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g21'), { groupId: 'g21', startedByName: null, startedAt: NOW }),
    );
    // denied: non-member (valid shape, caller is CAROL)
    await assertFails(setDoc(doc(dbFor(CAROL), 'activeRides', 'g21'), rideData('g21', CAROL)));
    // denied: unauthenticated
    await assertFails(setDoc(doc(dbFor(null), 'activeRides', 'g21'), rideData('g21', ALICE)));
    // allowed: authenticated current member, exact schema (null startedByName is permitted)
    await assertSucceeds(setDoc(doc(bob, 'activeRides', 'g21'), rideData('g21', BOB, { startedByName: 'Bob' })));
  });

  // ------------------------------------------------------------------ Case 14
  testCase(14, 'Ride start-once: second create cannot overwrite; app transaction returns existing', async () => {
    // g21 now has an active ride started by BOB (case 13).
    const bob = dbFor(BOB);
    const alice = dbFor(ALICE);
    // denied: a second plain create over the existing document is an update
    await assertFails(setDoc(doc(alice, 'activeRides', 'g21'), rideData('g21', ALICE)));
    await assertFails(setDoc(doc(bob, 'activeRides', 'g21'), rideData('g21', BOB, { startedByName: 'Bob' })));
    // denied: any field mutation while the ride is active
    await assertFails(updateDoc(doc(alice, 'activeRides', 'g21'), { startedBy: ALICE }));
    // denied: a malicious client transaction that always sets (ignoring existence)
    await assertFails(
      runTransaction(alice, async (tx) => {
        const ref = doc(alice, 'activeRides', 'g21');
        await tx.get(ref);
        tx.set(ref, rideData('g21', ALICE));
      }),
    );
    // allowed + idempotent: the app-shaped transaction reads first and does
    // NOT write when the ride already exists — the existing ride is returned.
    const retry = await assertSucceeds(startRideTransaction(bob, 'g21', BOB, 'Bob'));
    assert.equal(retry.created, false);
    assert.equal(retry.data.startedBy, BOB);
    // the document is untouched by the idempotent retry (the privileged
    // callback must contain the assertions — withSecurityRulesDisabled
    // eagerly invalidates its context and does not return the callback value)
    await privileged(async (db) => {
      const after = await getDoc(doc(db, 'activeRides', 'g21'));
      assert.equal(after.data().startedBy, BOB);
      assert.equal(after.data().startedByName, 'Bob');
    });
  });

  // ------------------------------------------------------------------ Case 15
  testCase(15, 'Ride end and lifecycle: member delete; unauth/non-member denied; restart after absence', async () => {
    await privileged(async (db) => {
      await setDoc(doc(db, 'activeRides', 'g22'), rideData('g22', ALICE, { startedByName: 'Alice' }));
    });
    // denied: non-member cannot end the ride
    await assertFails(deleteDoc(doc(dbFor(CAROL), 'activeRides', 'g22')));
    // denied: unauthenticated cannot end the ride
    await assertFails(deleteDoc(doc(dbFor(null), 'activeRides', 'g22')));
    // allowed: a current member who is NOT the starter ends the ride
    const ended = await assertSucceeds(endRideTransaction(dbFor(BOB), 'g22'));
    assert.equal(ended.ended.startedBy, ALICE);
    // the document is gone — absence is authoritative
    const gone = await getDoc(doc(dbFor(BOB), 'activeRides', 'g22'));
    assert.equal(gone.exists(), false);
    // idempotent end on the absent document: no destructive write, no error
    const again = await assertSucceeds(endRideTransaction(dbFor(ALICE), 'g22'));
    assert.equal(again.ended, null);
    // restart: only after the old document is absent may a new ride start
    // (nullable startedByName is permitted)
    await assertSucceeds(setDoc(doc(dbFor(ALICE), 'activeRides', 'g22'), rideData('g22', ALICE)));
    // the new ride is still immutable
    await assertFails(updateDoc(doc(dbFor(ALICE), 'activeRides', 'g22'), { startedBy: BOB }));
  });

  // ------------------------------------------------------------------ Case 16
  testCase(16, 'Ride membership changes: authorization follows current membership', async () => {
    // State: g22 has an active ride started by ALICE (end of case 15);
    // ALICE is owner, BOB is member.
    // another current member may end someone else's ride (starter need not be the ender)
    const firstEnd = await assertSucceeds(endRideTransaction(dbFor(BOB), 'g22'));
    assert.equal(firstEnd.ended.startedBy, ALICE);
    // BOB starts a new ride, then leaves the group
    await assertSucceeds(setDoc(doc(dbFor(BOB), 'activeRides', 'g22'), rideData('g22', BOB, { startedByName: 'Bob' })));
    await assertSucceeds(deleteDoc(doc(dbFor(BOB), 'members', memberDocId('g22', BOB))));
    // the departed starter can no longer read the ride
    await assertFails(getDoc(doc(dbFor(BOB), 'activeRides', 'g22')));
    // nor end it — authorization follows CURRENT membership, not who started
    await assertFails(deleteDoc(doc(dbFor(BOB), 'activeRides', 'g22')));
    // the owner (current member, not the starter) ends the orphaned ride —
    // this is exactly why end is not restricted to the starter
    const orphanEnd = await assertSucceeds(endRideTransaction(dbFor(ALICE), 'g22'));
    assert.equal(orphanEnd.ended.startedBy, BOB);
    // and a fresh ride may start again once the document is absent
    await assertSucceeds(setDoc(doc(dbFor(ALICE), 'activeRides', 'g22'), rideData('g22', ALICE, { startedByName: 'Alice' })));
  });
});

describe('Brick 7 Firestore Security Rules — live-location cases 17–22', () => {
  // Each case that needs an active ride seeds it through the privileged
  // setup with an explicit startedAt so the generation value is known and
  // stable across the case.

  // ------------------------------------------------------------------ Case 17
  testCase(17, 'Live publish: member writes own doc; unauth/non-member/other-uid denied', async () => {
    const rideStart = Timestamp.fromMillis(Date.now() - 60_000);
    await privileged(async (db) => {
      await setDoc(doc(db, 'activeRides', 'g30'), rideData('g30', ALICE, { startedByName: 'Alice', startedAt: rideStart }));
    });
    const bob = dbFor(BOB);
    // allowed: authenticated current member publishes own document, exact
    // schema, valid coords, server receive time as updatedAt, current
    // generation
    await assertSucceeds(
      setDoc(doc(bob, 'activeRides', 'g30', 'locations', BOB), locationData(BOB, { rideStartedAt: rideStart })),
    );
    // denied: unauthenticated
    await assertFails(
      setDoc(doc(dbFor(null), 'activeRides', 'g30', 'locations', ALICE), locationData(ALICE, { rideStartedAt: rideStart })),
    );
    // denied: non-member (CAROL is not in g30)
    await assertFails(
      setDoc(doc(dbFor(CAROL), 'activeRides', 'g30', 'locations', CAROL), locationData(CAROL, { rideStartedAt: rideStart })),
    );
    // denied: path uid != auth.uid (BOB writing as ALICE)
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g30', 'locations', ALICE), locationData(ALICE, { rideStartedAt: rideStart })),
    );
    // denied: path uid != data.uid (BOB writing doc id BOB but data.uid ALICE)
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g30', 'locations', BOB), locationData(ALICE, { rideStartedAt: rideStart })),
    );
    // denied: unauthenticated read of the location doc
    await assertFails(getDoc(doc(dbFor(null), 'activeRides', 'g30', 'locations', BOB)));
    // denied: non-member read
    await assertFails(getDoc(doc(dbFor(CAROL), 'activeRides', 'g30', 'locations', BOB)));
    // allowed: member reads another member's published doc (audience = group)
    await assertSucceeds(getDoc(doc(dbFor(ALICE), 'activeRides', 'g30', 'locations', BOB)));
  });

  // ------------------------------------------------------------------ Case 18
  testCase(18, 'Live publish validation: schema, coords, updatedAt, generation', async () => {
    const rideStart = Timestamp.fromMillis(Date.now() - 120_000);
    await privileged(async (db) => {
      await setDoc(doc(db, 'activeRides', 'g31'), rideData('g31', ALICE, { startedAt: rideStart }));
    });
    const bob = dbFor(BOB);
    const ref = () => doc(bob, 'activeRides', 'g31', 'locations', BOB);
    // denied: latitude out of range
    await assertFails(setDoc(ref(), locationData(BOB, { latitude: 91.0, rideStartedAt: rideStart })));
    // denied: longitude out of range
    await assertFails(setDoc(ref(), locationData(BOB, { longitude: -181.0, rideStartedAt: rideStart })));
    // denied: extra key beyond the agreed schema
    await assertFails(setDoc(ref(), { ...locationData(BOB, { rideStartedAt: rideStart }), speed: 3.2 }));
    // denied: missing required key (accuracyMeters removed)
    const noAccuracy = locationData(BOB, { rideStartedAt: rideStart });
    delete noAccuracy.accuracyMeters;
    await assertFails(setDoc(ref(), noAccuracy));
    // denied: updatedAt is a client-chosen time, not request.time
    await assertFails(
      setDoc(ref(), locationData(BOB, { updatedAt: Timestamp.fromMillis(Date.now() - 999_999), rideStartedAt: rideStart })),
    );
    // denied: wrong generation (rideStartedAt does not match the ride)
    await assertFails(
      setDoc(ref(), locationData(BOB, { rideStartedAt: Timestamp.fromMillis(Date.now() - 999_999) })),
    );
    // denied: no active ride at all for a group the caller belongs to —
    // g34 has memberships but we have not started its ride yet in this case
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g34', 'locations', BOB), locationData(BOB)),
    );
    // allowed baseline for the rest of the matrix
    await assertSucceeds(setDoc(ref(), locationData(BOB, { rideStartedAt: rideStart })));
  });

  // ------------------------------------------------------------------ Case 19
  testCase(19, 'Live read: member list allowed (generation is client-pinned); get generation-checked; non-member denied', async () => {
    const oldGen = Timestamp.fromMillis(Date.now() - 600_000);
    const currentGen = Timestamp.fromMillis(Date.now() - 30_000);
    await privileged(async (db) => {
      // g32: current ride at currentGen; BOB and ALICE have current-gen
      // docs; 'ghost-old' is a leftover previous-generation document.
      await setDoc(doc(db, 'activeRides', 'g32'), rideData('g32', ALICE, { startedAt: currentGen }));
      await setDoc(doc(db, 'activeRides', 'g32', 'locations', BOB), locationData(BOB, { rideStartedAt: currentGen }));
      await setDoc(doc(db, 'activeRides', 'g32', 'locations', ALICE), locationData(ALICE, { rideStartedAt: currentGen }));
      await setDoc(doc(db, 'activeRides', 'g32', 'locations', 'ghost-old'), locationData('ghost-old', { rideStartedAt: oldGen }));
    });
    const bob = dbFor(BOB);
    const locations = collection(dbFor(ALICE), 'activeRides', 'g32', 'locations');
    // allowed: member list pinned to the current generation (the app's
    // only query shape) — returns just the current-gen docs
    const ok = await assertSucceeds(
      getDocs(query(locations, where('rideStartedAt', '==', currentGen), limit(100))),
    );
    assert.equal(ok.docs.length, 2); // only current-gen docs; ghost-old filtered
    const ids = ok.docs.map((d) => d.id).sort();
    assert.deepEqual(ids, [ALICE, BOB]);
    // allowed-with-empty: list pinned to a made-up generation matches zero
    // documents — honest "nobody has published at that generation"
    const empty = await assertSucceeds(
      getDocs(query(locations, where('rideStartedAt', '==', Timestamp.fromMillis(Date.now() - 7_000_000)))),
    );
    assert.equal(empty.docs.length, 0);
    // DOCUMENTED LIMITATION (D-042): rules cannot inspect query filters
    // for list, so a member-sent unfiltered list is allowed by rules and
    // would return ghost-old too. The app never issues such a query; each
    // member's stop-sharing delete removes their own doc after a ride
    // ends, so leftovers only exist until cleanup. Asserted here so the
    // behavior is pinned, not discovered later.
    const unfiltered = await assertSucceeds(getDocs(query(locations)));
    assert.equal(unfiltered.docs.length, 3); // 2 current + 1 leftover
    // denied: non-member list (even with a valid generation pin)
    await assertFails(
      getDocs(query(collection(dbFor(CAROL), 'activeRides', 'g32', 'locations'), where('rideStartedAt', '==', currentGen))),
    );
    // denied: unauthenticated list
    await assertFails(
      getDocs(query(collection(dbFor(null), 'activeRides', 'g32', 'locations'), where('rideStartedAt', '==', currentGen))),
    );
    // allowed: member get of a current-gen doc
    await assertSucceeds(getDoc(doc(bob, 'activeRides', 'g32', 'locations', BOB)));
    // denied: member get of the PREVIOUS-generation doc (get rule checks
    // resource.data.rideStartedAt == ride.startedAt, so a direct read of a
    // stale pin is denied — individual reads are generation-safe)
    await assertFails(getDoc(doc(bob, 'activeRides', 'g32', 'locations', 'ghost-old')));
    // denied: collection listing the parent activeRides collection is still
    // denied (no enumeration of groups via the parent path)
    await assertFails(getDocs(collection(bob, 'activeRides')));
  });

  // ------------------------------------------------------------------ Case 20
  testCase(20, 'Live rate limit: update <5s denied; update after aged updatedAt allowed; create unaffected', async () => {
    const rideStart = Timestamp.fromMillis(Date.now() - 90_000);
    await privileged(async (db) => {
      await setDoc(doc(db, 'activeRides', 'g33'), rideData('g33', ALICE, { startedAt: rideStart }));
    });
    const bob = dbFor(BOB);
    const locRef = doc(bob, 'activeRides', 'g33', 'locations', BOB);
    // allowed: first publish (create — no prior state, no rate limit)
    await assertSucceeds(setDoc(locRef, locationData(BOB, { rideStartedAt: rideStart, latitude: 37.77 })));
    // denied: immediate update (updatedAt == request.time but <5s since
    // the previous write's updatedAt — the update rule's rate limit fires)
    await assertFails(setDoc(locRef, locationData(BOB, { rideStartedAt: rideStart, latitude: 37.78 })));
    // age the document's updatedAt past the 5s window via privileged setup
    // (the emulator has no clock control — D-042 documents this approach)
    await privileged(async (db) => {
      await setDoc(
        doc(db, 'activeRides', 'g33', 'locations', BOB),
        locationData(BOB, { rideStartedAt: rideStart, latitude: 37.78, updatedAt: Timestamp.fromMillis(Date.now() - 6_000) }),
        { merge: true },
      );
    });
    // allowed: update now satisfies request.time - resource.data.updatedAt >= 5s
    await assertSucceeds(setDoc(locRef, locationData(BOB, { rideStartedAt: rideStart, latitude: 37.79 })));
    // denied: generation may not change on update (rideStartedAt immutable)
    await assertFails(
      setDoc(locRef, locationData(BOB, { rideStartedAt: Timestamp.fromMillis(Date.now() - 500_000), latitude: 37.8 })),
    );
  });

  // ------------------------------------------------------------------ Case 21
  testCase(21, 'Live delete: own cleanup allowed even after ride end; others/unauth denied', async () => {
    const rideStart = Timestamp.fromMillis(Date.now() - 45_000);
    await privileged(async (db) => {
      await setDoc(doc(db, 'activeRides', 'g34'), rideData('g34', ALICE, { startedAt: rideStart }));
      await setDoc(doc(db, 'activeRides', 'g34', 'locations', BOB), locationData(BOB, { rideStartedAt: rideStart }));
      await setDoc(doc(db, 'activeRides', 'g34', 'locations', ALICE), locationData(ALICE, { rideStartedAt: rideStart }));
    });
    const bob = dbFor(BOB);
    const alice = dbFor(ALICE);
    // denied: BOB cannot delete ALICE's document
    await assertFails(deleteDoc(doc(bob, 'activeRides', 'g34', 'locations', ALICE)));
    // denied: unauthenticated cannot delete anyone's document
    await assertFails(deleteDoc(doc(dbFor(null), 'activeRides', 'g34', 'locations', BOB)));
    // denied: non-member cannot delete
    await assertFails(deleteDoc(doc(dbFor(CAROL), 'activeRides', 'g34', 'locations', BOB)));
    // the ride ends (any member — brick 6 rule)
    await assertSucceeds(runTransaction(alice, async (tx) => {
      const ref = doc(alice, 'activeRides', 'g34');
      const snap = await tx.get(ref);
      assert.equal(snap.exists(), true);
      tx.delete(ref);
    }));
    // AFTER ride end: BOB can still delete his OWN document — cleanup must
    // work when there is no ride document to get() (delete rule does not
    // require the ride or current membership)
    await assertSucceeds(deleteDoc(doc(bob, 'activeRides', 'g34', 'locations', BOB)));
    // ALICE cleans up her own as well (idempotent even if already gone)
    await assertSucceeds(deleteDoc(doc(alice, 'activeRides', 'g34', 'locations', ALICE)));
    // deleting an absent document is success (idempotent stop-sharing)
    await assertSucceeds(deleteDoc(doc(bob, 'activeRides', 'g34', 'locations', BOB)));
  });

  // ------------------------------------------------------------------ Case 22
  testCase(22, 'Live ride-end + restart: old-generation docs invisible to new ride; publish requires new gen', async () => {
    const gen1 = Timestamp.fromMillis(Date.now() - 300_000);
    const gen2 = Timestamp.fromMillis(Date.now() - 5_000);
    const bob = dbFor(BOB);
    const alice = dbFor(ALICE);
    await privileged(async (db) => {
      // gen1: ride active; BOB's location doc is seeded with an OLD
      // updatedAt so subsequent client updates are not rate-limited by
      // the privileged write's timestamp (emulator has no clock control).
      await setDoc(doc(db, 'activeRides', 'g35'), rideData('g35', ALICE, { startedAt: gen1 }));
      await setDoc(
        doc(db, 'activeRides', 'g35', 'locations', BOB),
        locationData(BOB, { rideStartedAt: gen1, updatedAt: Timestamp.fromMillis(Date.now() - 60_000) }),
      );
    });
    // publish refresh with gen1 while gen1 is current — allowed (update,
    // updatedAt aged past the 5s rate limit by the privileged seed)
    await assertSucceeds(
      setDoc(doc(bob, 'activeRides', 'g35', 'locations', BOB), locationData(BOB, { rideStartedAt: gen1, latitude: 40.0 })),
    );
    // end gen1
    await assertSucceeds(runTransaction(alice, async (tx) => {
      const ref = doc(alice, 'activeRides', 'g35');
      const snap = await tx.get(ref);
      tx.delete(ref);
    }));
    // while NO ride is active: publish denied (get() on the missing ride
    // faults → deny; there is no generation to validate against)
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g35', 'locations', BOB), locationData(BOB, { rideStartedAt: gen1 })),
    );
    // BOB cleans up (stop-sharing) — own delete works even with no ride
    await assertSucceeds(deleteDoc(doc(bob, 'activeRides', 'g35', 'locations', BOB)));
    // start gen2 (new startedAt)
    await assertSucceeds(setDoc(doc(alice, 'activeRides', 'g35'), rideData('g35', ALICE, { startedAt: gen2 })));
    // publishing with the OLD generation is denied (does not match ride.startedAt)
    await assertFails(
      setDoc(doc(bob, 'activeRides', 'g35', 'locations', BOB), locationData(BOB, { rideStartedAt: gen1 })),
    );
    // publishing with the NEW generation is allowed (fresh create after
    // cleanup — latest-value-only, no history carried over)
    await assertSucceeds(
      setDoc(doc(bob, 'activeRides', 'g35', 'locations', BOB), locationData(BOB, { rideStartedAt: gen2, latitude: 40.5 })),
    );
    // a gen2-pinned query returns ONLY gen2 docs
    const ok = await assertSucceeds(
      getDocs(query(collection(alice, 'activeRides', 'g35', 'locations'), where('rideStartedAt', '==', gen2), limit(100))),
    );
    assert.equal(ok.docs.length, 1);
    assert.equal(ok.docs[0].id, BOB);
    assert.equal(ok.docs[0].data().rideStartedAt.toMillis(), gen2.toMillis());
    // a gen1-pinned query matches zero docs (BOB's doc was cleaned up and
    // recreated at gen2; nothing from gen1 remains) — succeeds empty,
    // consistent with case 19's made-up-generation behavior
    const stale = await assertSucceeds(
      getDocs(query(collection(alice, 'activeRides', 'g35', 'locations'), where('rideStartedAt', '==', gen1))),
    );
    assert.equal(stale.docs.length, 0);
  });
});
