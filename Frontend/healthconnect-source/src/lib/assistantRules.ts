/**
 * HealthConnect Assistant: a rule-based helper. It does not use an AI model, does not
 * diagnose and does not store messages. It recognises urgent situations first, then
 * points the patient to the right part of the app or the right kind of doctor.
 */

export type AssistantUrgency = 'EMERGENCY' | 'CRISIS' | 'ROUTINE';

export interface AssistantAction {
  label: string;
  path: string;
}

export interface AssistantReply {
  intent: string;
  urgency: AssistantUrgency;
  text: string;
  actions: AssistantAction[];
}

export const EMERGENCY_NUMBER = '112';
export const AMBULANCE_NUMBER = '108';
/** Tele-MANAS, the Government of India's free 24x7 mental-health helpline. */
export const MENTAL_HEALTH_HELPLINE = '14416';

export const ASSISTANT_DISCLAIMER =
  'The HealthConnect Assistant gives general guidance and app help. It is not a doctor and cannot diagnose. In an emergency call 112.';

export const SUGGESTED_PROMPTS = [
  'I have had a fever and sore throat for two days',
  'How do I book an appointment?',
  'Where can I upload my lab report?',
  'Check my insurance claim',
];

const EMERGENCY_SIGNS = [
  'chest pain', 'chest tightness', 'cant breathe', 'can not breathe', 'cannot breathe', 'not breathing',
  'difficulty breathing', 'trouble breathing', 'unconscious', 'fainted', 'passed out', 'seizure', 'fits',
  'stroke', 'face drooping', 'slurred speech', 'heavy bleeding', 'bleeding a lot', 'severe bleeding',
  'poison', 'overdose', 'snake bite', 'severe burn', 'accident', 'choking', 'heart attack',
];

const CRISIS_SIGNS = [
  'suicide', 'suicidal', 'kill myself', 'end my life', 'want to die', 'self harm', 'self-harm',
  'hurt myself', 'no reason to live',
];

/** Symptom words mapped to the specialization a patient would usually see first. */
const SPECIALITIES: Array<{ words: string[]; speciality: string; note: string }> = [
  { words: ['fever', 'cold', 'cough', 'sore throat', 'flu', 'body ache', 'weakness', 'headache'], speciality: 'General Physician', note: 'A general physician is the usual first stop for fever, cough and body aches.' },
  { words: ['skin', 'rash', 'itch', 'acne', 'pimple', 'eczema'], speciality: 'Dermatologist', note: 'A dermatologist treats skin, hair and nail problems.' },
  { words: ['tooth', 'teeth', 'gum', 'dental'], speciality: 'Dentist', note: 'A dentist looks after teeth and gums.' },
  { words: ['ear', 'nose', 'sinus', 'tonsil', 'hearing'], speciality: 'ENT Specialist', note: 'An ENT specialist treats ear, nose and throat problems.' },
  { words: ['eye', 'vision', 'blurry'], speciality: 'Ophthalmologist', note: 'An ophthalmologist treats eye and vision problems.' },
  { words: ['stomach', 'acidity', 'vomit', 'diarrhoea', 'diarrhea', 'constipation', 'abdominal'], speciality: 'Gastroenterologist', note: 'A gastroenterologist treats stomach and digestion problems; for a short illness start with a general physician.' },
  { words: ['joint', 'knee', 'back pain', 'fracture', 'bone', 'shoulder'], speciality: 'Orthopedic', note: 'An orthopedic doctor treats bones, joints and muscles.' },
  { words: ['blood pressure', 'bp', 'palpitation', 'heartbeat'], speciality: 'Cardiologist', note: 'A cardiologist treats heart and blood-pressure problems.' },
  { words: ['sugar', 'diabetes', 'thyroid'], speciality: 'Endocrinologist', note: 'An endocrinologist treats diabetes, thyroid and hormone problems.' },
  { words: ['pregnan', 'period', 'menstrual'], speciality: 'Gynecologist', note: 'A gynecologist looks after women\'s reproductive health and pregnancy.' },
  { words: ['child', 'baby', 'infant', 'kid'], speciality: 'Pediatrician', note: 'A pediatrician treats babies and children.' },
  { words: ['anxiety', 'stress', 'depress', 'sleep', 'panic'], speciality: 'Psychiatrist', note: 'A psychiatrist or counsellor can help with stress, sleep, anxiety and low mood.' },
];

const APP_TOPICS: Array<{ intent: string; words: string[]; text: string; actions: AssistantAction[] }> = [
  { intent: 'APPOINTMENT', words: ['appointment', 'book', 'consultation', 'reschedule', 'cancel visit'],
    text: 'To book, open Doctors, choose a doctor and pick a free time slot. Your bookings, reschedules and cancellations are under Appointments.',
    actions: [{ label: 'Find a doctor', path: '/app/doctors' }, { label: 'My appointments', path: '/app/appointments' }] },
  { intent: 'RECORDS', words: ['record', 'report', 'upload', 'lab result', 'scan', 'x-ray', 'document'],
    text: 'Medical Records holds your reports. Upload a PDF, JPG or PNG up to 10 MB. Only you can see them unless you give a doctor consent.',
    actions: [{ label: 'Medical records', path: '/app/medical-records' }, { label: 'Manage consent', path: '/app/consent' }] },
  { intent: 'PRESCRIPTION', words: ['prescription', 'medicine', 'pharmacy', 'tablet', 'order'],
    text: 'Prescriptions from your doctors are under Prescriptions. You can order medicines from the Pharmacy; prescription-only medicines need a valid prescription.',
    actions: [{ label: 'Prescriptions', path: '/app/prescriptions' }, { label: 'Pharmacy', path: '/app/pharmacy' }] },
  { intent: 'DIAGNOSTICS', words: ['test', 'blood test', 'lab', 'diagnostic', 'sample collection'],
    text: 'Diagnostics lets you book lab tests at a centre or, where offered, home sample collection.',
    actions: [{ label: 'Book a lab test', path: '/app/diagnostics' }] },
  { intent: 'INSURANCE', words: ['insurance', 'claim', 'policy', 'cashless', 'reimburse'],
    text: 'Insurance shows your saved policies and the status of each claim. Open a claim to see its documents and history.',
    actions: [{ label: 'Insurance', path: '/app/insurance' }, { label: 'My claims', path: '/app/insurance/claims' }] },
  { intent: 'BLOOD', words: ['blood bank', 'blood donor', 'need blood', 'plasma'],
    text: 'Blood Banks lists nearby banks with their available blood groups and contact numbers.',
    actions: [{ label: 'Blood banks', path: '/app/blood-banks' }] },
  { intent: 'HOSPITAL', words: ['hospital', 'icu', 'bed'],
    text: 'Hospitals lists nearby hospitals with emergency, ICU and bed availability where the hospital has shared it.',
    actions: [{ label: 'Hospitals', path: '/app/hospitals' }] },
  { intent: 'NFC', words: ['nfc', 'health card', 'emergency card'],
    text: 'Your NFC health card lets a verified doctor see the summary you have consented to. You can revoke or replace the card at any time.',
    actions: [{ label: 'NFC card', path: '/app/nfc' }] },
];

export function normalise(message: string): string {
  return message.toLowerCase().replace(/[’']/g, '').replace(/[^a-z0-9\s-]/g, ' ').replace(/\s+/g, ' ').trim();
}

function mentions(text: string, words: string[]): boolean {
  return words.some(word => text.includes(word));
}

export function assistantReply(message: string): AssistantReply {
  const text = normalise(message);
  if (!text) {
    return { intent: 'EMPTY', urgency: 'ROUTINE', text: 'Type a question about your health or about using HealthConnect.', actions: [] };
  }
  if (mentions(text, CRISIS_SIGNS)) {
    return {
      intent: 'CRISIS', urgency: 'CRISIS',
      text: `You don't have to go through this alone. Please call Tele-MANAS on ${MENTAL_HEALTH_HELPLINE}, free and open 24 hours, to talk to a trained counsellor now. If you might act on these thoughts or are in danger, call ${EMERGENCY_NUMBER} or go to the nearest emergency department, and tell someone you trust.`,
      actions: [{ label: 'Emergency help', path: '/app/emergency' }],
    };
  }
  if (mentions(text, EMERGENCY_SIGNS)) {
    return {
      intent: 'EMERGENCY', urgency: 'EMERGENCY',
      text: `This could be a medical emergency. Call ${EMERGENCY_NUMBER} (or ${AMBULANCE_NUMBER} for an ambulance) now, or use the SOS button. Do not wait for an appointment.`,
      actions: [{ label: 'Open Emergency SOS', path: '/app/emergency' }, { label: 'Nearby hospitals', path: '/app/hospitals' }],
    };
  }
  const topic = APP_TOPICS.find(item => mentions(text, item.words));
  const speciality = SPECIALITIES.find(item => mentions(text, item.words));
  if (speciality && (!topic || topic.intent === 'APPOINTMENT')) {
    return {
      intent: 'SYMPTOM', urgency: 'ROUTINE',
      text: `${speciality.note} I can't diagnose you, but a ${speciality.speciality} is a sensible place to start. Get help sooner if symptoms get worse, last more than a few days or you feel very unwell.`,
      actions: [
        { label: `Find a ${speciality.speciality}`, path: `/app/doctors?search=${encodeURIComponent(speciality.speciality)}` },
        { label: 'Book a lab test', path: '/app/diagnostics' },
      ],
    };
  }
  if (topic) return { intent: topic.intent, urgency: 'ROUTINE', text: topic.text, actions: topic.actions };
  if (mentions(text, ['hi', 'hello', 'hey', 'namaste'])) {
    return { intent: 'GREETING', urgency: 'ROUTINE', text: 'Hello! Tell me how you are feeling, or ask how to book, upload a report, order medicines or check a claim.', actions: [] };
  }
  return {
    intent: 'UNKNOWN', urgency: 'ROUTINE',
    text: 'I am not sure I understood. I can suggest which kind of doctor to see for a symptom, or help you book appointments, upload reports, order medicines, book lab tests and check insurance claims.',
    actions: [{ label: 'Find a doctor', path: '/app/doctors' }],
  };
}
