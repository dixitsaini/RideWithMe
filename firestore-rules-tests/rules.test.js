/**
 * Firestore Security Rules — Brick 5 verification matrix (11 cases).
 *
 * Runs against the LOCAL Firestore emulator only (firebase emulators:exec,
 * project id demo-rider-rules-test — the demo- prefix is hard-rejected by
 * production Firebase endpoints, so this suite cannot touch real data).
 *
 * Loads the repository's actual ../firestore.rules. Fixtures are seeded
 * through the privileged test setup (withSecurityRulesDisabled), never
 * through the client permissions under evaluation.
 *
 * Case numbering matches docs/VERIFICATION_RESULTS_BRICK5.md §4.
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
  getDocs,
  writeBatch,
  runTransaction,
  Timestamp,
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
    // base memberships
    ['members', memberDocId('g1', ALICE), memberData('g1', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g1', BOB), memberData('g1', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g4', ALICE), memberData('g4', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g5', ALICE), memberData('g5', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g5', BOB), memberData('g5', BOB, 'MEMBER', { displayName: 'Bob' })],
    ['members', memberDocId('g6', ALICE), memberData('g6', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g8', ALICE), memberData('g8', ALICE, 'OWNER', { displayName: 'Alice' })],
    ['members', memberDocId('g9', ALICE), memberData('g9', ALICE, 'OWNER', { displayName: 'Alice' })],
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
