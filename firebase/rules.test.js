import { test, before, after, beforeEach } from 'node:test'
import { readFileSync } from 'node:fs'
import { initializeTestEnvironment as init, assertFails as no, assertSucceeds as ok } from '@firebase/rules-unit-testing'
import { doc, getDoc, getDocs, setDoc, updateDoc, deleteDoc, collection, writeBatch, runTransaction, serverTimestamp as now, Timestamp, query, orderBy, where } from 'firebase/firestore'

let env
const as = u => env.authenticatedContext(u).firestore()
before(async () => { env = await init({ projectId: 'demo-tdc', firestore: { rules: readFileSync('firestore.rules', 'utf8') } }) })
after(() => env.cleanup()); beforeEach(() => env.clearFirestore())

const CODE = 'ABCDEFGH2345'
const createHouse = (u, h) => { const d = as(u), b = writeBatch(d); b.set(doc(d, 'houses', h), { name: h, owner: u, createdAt: now() }); b.set(doc(d, `houses/${h}/members/${u}`), { name: u, role: 'owner', joinedAt: now() }); return b.commit() }
const invite = (u, h, code = CODE, ms = 3600e3) => setDoc(doc(as(u), 'invites', code), { house: h, houseName: h, createdBy: u, createdAt: now(), expiresAt: Timestamp.fromMillis(Date.now() + ms), status: 'active', claimedBy: null })
const claim = (u, h, code = CODE) => { const d = as(u), b = writeBatch(d); b.update(doc(d, 'invites', code), { status: 'claimed', claimedBy: u }); b.set(doc(d, `houses/${h}/requests/${u}`), { name: u, invite: code, createdAt: now() }); return b.commit() }
const approve = (o, h, u, code = CODE) => { const d = as(o), b = writeBatch(d); b.set(doc(d, `houses/${h}/members/${u}`), { name: u, role: 'member', joinedAt: now(), invite: code }); b.update(doc(d, 'invites', code), { status: 'used' }); b.delete(doc(d, `houses/${h}/requests/${u}`)); return b.commit() }
const rec = (u, h, id = 'x', extra = {}) => setDoc(doc(as(u), `houses/${h}/records/expense:${id}`), { type: 'expense', id, fields: { id: '"x"' }, clocks: { id: '1' }, by: u, at: now(), ...extra })
const family = async () => { await createHouse('dona', 'A'); await invite('dona', 'A'); await claim('home', 'A'); await approve('dona', 'A', 'home') }

test('flux complet: crear, convidar, reclamar, confirmar i compartir', async () => {
  await ok(createHouse('dona', 'A')); await ok(invite('dona', 'A')); await ok(claim('home', 'A'))
  await no(getDocs(collection(as('home'), 'houses/A/records')))            // encara sense confirmar
  await ok(getDocs(collection(as('dona'), 'houses/A/requests'))); await ok(approve('dona', 'A', 'home'))
  await ok(rec('home', 'A')); await ok(rec('dona', 'A', 'y')); await ok(getDocs(query(collection(as('home'), 'houses/A/records'), where('at', '>=', Timestamp.fromMillis(0)), orderBy('at')))); await ok(getDocs(collection(as('home'), 'houses/A/members')))
})
test('una família no accedeix a les dades d\'una altra', async () => {   // prova obligatòria 29
  await family(); await rec('dona', 'A'); await createHouse('extern', 'B')
  for (const u of ['extern']) { await no(getDoc(doc(as(u), 'houses/A'))); await no(getDocs(collection(as(u), 'houses/A/records'))); await no(getDoc(doc(as(u), 'houses/A/records/expense:x'))); await no(rec(u, 'A', 'z')); await no(getDocs(collection(as(u), 'houses/A/members'))); await no(getDocs(collection(as(u), 'houses/A/requests'))) }
  const anon = env.unauthenticatedContext().firestore(); await no(getDoc(doc(anon, 'houses/A'))); await no(getDoc(doc(anon, 'invites', CODE)))
  await no(getDocs(collection(as('extern'), 'houses')))
})
test('ningú no pot entrar sol ni fer-se propietari', async () => {
  await createHouse('dona', 'A'); await no(setDoc(doc(as('extern'), 'houses/A/members/extern'), { name: 'x', role: 'member', joinedAt: now() })); await no(setDoc(doc(as('extern'), 'houses/A/members/extern'), { name: 'x', role: 'owner', joinedAt: now() }))
  await no(updateDoc(doc(as('extern'), 'houses/A'), { owner: 'extern' })); await no(updateDoc(doc(as('dona'), 'houses/A'), { owner: 'extern' })); await no(setDoc(doc(as('extern'), 'houses/A'), { name: 'A', owner: 'extern', createdAt: now() }))
  await invite('dona', 'A'); await claim('home', 'A'); await no(approve('home', 'A', 'home'))
})
test('la invitació és d\'un sol ús', async () => { await family(); await no(claim('altre', 'A')); await no(updateDoc(doc(as('dona'), 'invites', CODE), { status: 'active' })) })
test('dues persones no poden reclamar la mateixa', async () => { await createHouse('dona', 'A'); await invite('dona', 'A'); await claim('home', 'A'); await no(claim('altre', 'A')); await no(approve('dona', 'A', 'altre')) })
test('la invitació caducada o revocada no serveix', async () => {
  await createHouse('dona', 'A'); await invite('dona', 'A', CODE, -1000); await no(claim('home', 'A'))
  await invite('dona', 'A', 'REVOCADA2345'); await ok(updateDoc(doc(as('dona'), 'invites', 'REVOCADA2345'), { status: 'revoked' })); await no(claim('home', 'A', 'REVOCADA2345'))
  await no(invite('dona', 'A', 'LLARGA234567', 100 * 3600e3)); await no(invite('home', 'A', 'ALIENA234567')); await no(getDocs(collection(as('home'), 'invites')))
})
test('no es pot demanar entrar a una casa amb la invitació d\'una altra', async () => { await createHouse('dona', 'A'); await createHouse('extern', 'B'); await invite('extern', 'B'); await no(claim('home', 'A')) })
test('revocar l\'accés talla la lectura i l\'escriptura', async () => { await family(); await ok(rec('home', 'A')); await no(deleteDoc(doc(as('home'), 'houses/A/members/dona'))); await ok(deleteDoc(doc(as('dona'), 'houses/A/members/home'))); await no(rec('home', 'A')); await no(getDocs(collection(as('home'), 'houses/A/records'))); await no(claim('home', 'A')) })
test('registres: identitat, hora del servidor i clau coherents', async () => { await family(); await no(rec('home', 'A', 'x', { by: 'dona' })); await no(rec('home', 'A', 'x', { at: Timestamp.now() })); await no(rec('home', 'A', 'x', { id: 'altre' })); await no(rec('home', 'A', 'x', { extra: 1 })); await ok(rec('home', 'A')); await no(deleteDoc(doc(as('home'), 'houses/A/records/expense:x'))) })
test('un membre pot marxar; la creadora no es pot treure', async () => { await family(); await ok(deleteDoc(doc(as('home'), 'houses/A/members/home'))); await no(deleteDoc(doc(as('dona'), 'houses/A/members/dona'))) })
test('un lot de 40 registres cap dins dels límits de les regles', async () => { await family(); const d = as('home'); await ok(runTransaction(d, async t => { const refs = [...Array(40)].map((_, i) => doc(d, `houses/A/records/expense:n${i}`)); for (const r of refs) await t.get(r); refs.forEach((r, i) => t.set(r, { type: 'expense', id: 'n' + i, fields: { id: `"n${i}"` }, clocks: { id: '1' }, by: 'home', at: now() })) })) })
test('un membre d\'una casa no veu ni escriu en una altra on no és', async () => { await family(); await createHouse('extern', 'B'); await rec('extern', 'B'); await no(getDocs(collection(as('home'), 'houses/B/records'))); await no(rec('home', 'B', 'q')); await no(getDocs(collection(as('dona'), 'houses/B/members'))) })
test('repetir una baixa ja feta es denega sense efectes', async () => { await family(); const m = u => deleteDoc(doc(as(u), 'houses/A/members/home')); await ok(m('home')); await no(m('home')); await no(rec('home', 'A')) })
