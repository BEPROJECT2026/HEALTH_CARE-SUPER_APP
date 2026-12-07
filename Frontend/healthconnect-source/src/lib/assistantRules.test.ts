import test from 'node:test';
import assert from 'node:assert/strict';
import { assistantReply, EMERGENCY_NUMBER, MENTAL_HEALTH_HELPLINE, normalise } from './assistantRules';

test('emergency signs are escalated before anything else', () => {
  for (const message of ['I have chest pain and sweating', 'my father cant breathe', 'She fainted after a fall', 'possible overdose']) {
    const reply = assistantReply(message);
    assert.equal(reply.urgency, 'EMERGENCY', message);
    assert.ok(reply.text.includes(EMERGENCY_NUMBER));
    assert.equal(reply.actions[0].path, '/app/emergency');
  }
});

test('crisis messages give the national helpline and never routine advice', () => {
  for (const message of ['I want to end my life', 'thinking about suicide', "I've been wanting to hurt myself"]) {
    const reply = assistantReply(message);
    assert.equal(reply.urgency, 'CRISIS', message);
    assert.ok(reply.text.includes(MENTAL_HEALTH_HELPLINE));
    assert.ok(reply.text.includes(EMERGENCY_NUMBER));
  }
  // A crisis wins even when an emergency sign is also present.
  assert.equal(assistantReply('took an overdose because I want to die').urgency, 'CRISIS');
});

test('symptoms suggest a kind of doctor without diagnosing', () => {
  const fever = assistantReply('I have had a fever and sore throat for two days');
  assert.equal(fever.intent, 'SYMPTOM');
  assert.equal(fever.urgency, 'ROUTINE');
  assert.ok(fever.text.includes('General Physician'));
  assert.ok(fever.text.includes("can't diagnose"));
  assert.equal(fever.actions[0].path, '/app/doctors?search=General%20Physician');
  assert.ok(assistantReply('itchy rash on my arm').text.includes('Dermatologist'));
  assert.ok(assistantReply('my baby has a cough').text.includes('General Physician') || assistantReply('my baby has a cough').text.includes('Pediatrician'));
});

test('app questions route to the right screen', () => {
  assert.equal(assistantReply('How do I book an appointment?').actions[0].path, '/app/doctors');
  assert.equal(assistantReply('Where can I upload my lab report?').intent, 'RECORDS');
  assert.equal(assistantReply('Check my insurance claim').actions[1].path, '/app/insurance/claims');
  assert.equal(assistantReply('need blood bank nearby').intent, 'BLOOD');
});

test('empty, greeting and unknown input are handled safely', () => {
  assert.equal(assistantReply('   ').intent, 'EMPTY');
  assert.equal(assistantReply('Hello').intent, 'GREETING');
  assert.equal(assistantReply('what is the capital of peru').intent, 'UNKNOWN');
  assert.equal(normalise("I'm  OK!!"), 'im ok');
});
