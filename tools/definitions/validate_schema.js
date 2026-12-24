// Check 2 of definitions/README.md, "Validating": strict JSON Schema validation.
//
// Validates the JSON form of every document (build/json/, written by validate_ld.js) against
// definitions/schema/definitions.schema.json with Ajv in strict mode. Then it runs negative
// controls: copies of real tests with one deliberate defect each, which the schema must
// reject. A schema that accepts everything would pass the first half; the controls are what
// show it rejects anything.
const fs = require('fs');
const path = require('path');
const Ajv2020 = require('ajv/dist/2020');
const addFormats = require('ajv-formats');

const REPO = path.resolve(__dirname, '..', '..');
const OUT = path.join(__dirname, 'build', 'json');
const ajv = new Ajv2020({ allErrors: true, strict: true });
addFormats(ajv);
const validate = ajv.compile(JSON.parse(fs.readFileSync(path.join(REPO, 'definitions', 'schema', 'definitions.schema.json'), 'utf8')));

// The vocabulary is checked as JSON-LD only (validate_ld.js); everything else must validate.
const docs = {};
(function walk(d) {
  for (const e of fs.readdirSync(d, { withFileTypes: true })) {
    const p = path.join(d, e.name);
    if (e.isDirectory()) walk(p);
    else if (e.name.endsWith('.json') && e.name !== 'vocab.json') docs[path.relative(OUT, p).replace(/\\/g, '/')] = JSON.parse(fs.readFileSync(p, 'utf8'));
  }
})(OUT);

let bad = 0;
for (const [rel, doc] of Object.entries(docs)) {
  if (!validate(doc)) {
    bad++;
    console.log('INVALID', rel);
    for (const er of validate.errors.slice(0, 8)) console.log('   ', er.instancePath, er.message, JSON.stringify(er.params));
  }
}
console.log(`${Object.keys(docs).length} documents checked against the schema, ${bad} invalid`);

// Negative controls: the schema must reject every one of these.
const find = (pred) => {
  for (const [file, d] of Object.entries(docs)) {
    const i = (d.entries || []).findIndex(pred);
    if (i >= 0) return [file, i];
  }
  throw new Error('no test matches a control\'s precondition');
};
const control = (pred, mutate) => {
  const [file, i] = find(pred);
  const d = JSON.parse(JSON.stringify(docs[file]));
  mutate(d.entries[i]);
  return validate(d);
};
const flow = t => Array.isArray(t.steps);
const short = t => 'request' in t;
const advertised = t => t.prereqs && t.prereqs.advertises;
const pre = t => 'prereqs' in t;
const dataPre = t => pre(t) && 'dataResource' in t.prereqs.hierarchy[0];
const chal = t => short(t) && 'authenticationChallenge' in t.response;
const rule = t => t.type === 'ObservationTest';
const ruleAnyOf = t => rule(t) && 'anyOf' in t.expect;
const ruleTask = t => rule(t) && 'task' in t;
const ruleCredential = t => rule(t) && 'credential' in t.expect;
const ruleDelivery = t => rule(t) && t.observe.role === 'delivery';
const controls = {
  'typo key statusCod': [flow, t => { t.steps[0].response.statusCod = 200; }],
  'malformed template ${test.container': [flow, t => { t.steps[0].request.url = '${test.container'; }],
  'two bodies': [flow, t => { t.steps[0].request.body = 'x'; t.steps[0].request.bodyJSON = {}; }],
  'unknown trait': [flow, t => { t.traits.push('Webhooks'); }],
  'undated source': [flow, t => { t.source.push('https://www.w3.org/TR/lws10-core/#metadata'); }],
  'neither steps nor request': [flow, t => { delete t.steps; }],
  'steps and request together': [flow, t => { t.request = t.steps[0].request; t.response = t.steps[0].response; }],
  'request without response': [short, t => { delete t.response; }],
  'short-form typo reponse': [short, t => { t.reponse = t.response; delete t.response; }],
  'prerequisite that is both kinds': [pre, t => { const e = t.prereqs.hierarchy[0]; e.container = 'x'; e.dataResource = 'y'; }],
  'prerequisite of neither kind': [pre, t => { const e = t.prereqs.hierarchy[0]; delete e.container; delete e.dataResource; }],
  'data resource without content': [dataPre, t => { const e = t.prereqs.hierarchy[0]; delete e.body; delete e.bodyURL; delete e.bodyJSON; }],
  'data resource without contentType': [dataPre, t => { delete t.prereqs.hierarchy[0].contentType; }],
  'container with a body': [pre, t => { t.prereqs.hierarchy = [{ container: 'box', body: 'x' }]; }],
  'absent entry with a grant': [pre, t => { t.prereqs.hierarchy = [{ container: 'box', absent: true, authorization: { read: ['anonymous'] } }]; }],
  'grant with an action the draft does not define (write)': [pre, t => { t.prereqs.hierarchy = [{ container: 'box', authorization: { write: ['bob'] } }]; }],
  'empty authorization': [pre, t => { t.prereqs.hierarchy = [{ container: 'box', authorization: {} }]; }],
  'challenge without wwwAuthenticate': [chal, t => { delete t.response.authenticationChallenge.wwwAuthenticate; }],
  'challenge with the 0.1.0 scheme key': [chal, t => { const c = t.response.authenticationChallenge; c.scheme = c.wwwAuthenticate; delete c.wwwAuthenticate; }],
  'asUri with an unknown operator': [chal, t => { t.response.authenticationChallenge.asUri = { equals: 'x' }; }],
  // Client rules (format 0.8.0, OBSERVATION.md).
  'client rule with steps': [rule, t => { t.steps = [{ label: 'x', request: { method: 'GET', url: 'x' }, response: { statusCode: 200 } }]; }],
  'client rule without guidance': [rule, t => { delete t.guidance; }],
  'client rule without requirements': [rule, t => { delete t.requirements; }],
  'client rule in an unknown area': [rule, t => { t.area = 'auth'; }],
  'client rule with an unknown role': [rule, t => { t.observe.role = 'resource'; }],
  'client rule with an unknown condition term': [rule, t => { t.expect.identity = 'alice'; }],
  'client rule with after in expect': [rule, t => { t.expect.after = { statusCode: 415 }; }],
  'client rule with sameTarget outside a trigger': [rule, t => { t.observe.sameTarget = true; }],
  'client rule with an empty expect': [rule, t => { t.expect = {}; }],
  'client rule with a lower-case method': [rule, t => { t.observe.method = 'put'; }],
  'client rule with anyOf of one': [ruleAnyOf, t => { t.expect.anyOf = t.expect.anyOf.slice(0, 1); }],
  'server test with observe': [rule, t => { t.type = 'ValidationTest'; }],
  'task without a prompt': [ruleTask, t => { delete t.task.prompt; }],
  'task arming an unknown fault': [ruleTask, t => { t.task.arm = 'preconditionFailed'; }],
  'task with an unknown key': [ruleTask, t => { t.task.repeat = true; }],
  'client rule with an unknown credential source': [ruleCredential, t => { t.observe.credentialSource = 'selfSigned'; }],
  'credential with a part other than header and claims': [ruleCredential, t => { t.expect.credential.payload = t.expect.credential.claims || t.expect.credential.header; }],
  'empty credential': [ruleCredential, t => { t.expect.credential = {}; }],
  'form that is not a list': [ruleCredential, t => { t.expect.form = { pointer: '/resource', jsonType: 'string' }; }],
  'discoveryValid that is not a boolean': [ruleCredential, t => { t.expect.discoveryValid = 'yes'; }],
  'client rule with an unknown delivery signature': [ruleDelivery, t => { t.observe.deliverySignature = 'forged'; }],
  'inboxShared that is not a boolean': [ruleDelivery, t => { t.expect.inboxShared = 'no'; }],
  'task arming the dropped stale-created forgery': [ruleTask, t => { t.task.arm = 'forgedStaleCreated'; }],
  // Number bounds (format 0.19.0).
  'minus without a bound': [ruleCredential, t => { t.expect.credential.claims = [{ pointer: '/exp', minus: '/iat' }]; }],
  'maximum that is not a number': [ruleCredential, t => { t.expect.credential.claims = [{ pointer: '/exp', maximum: '300' }]; }],
  'minus that is not a pointer': [ruleCredential, t => { t.expect.credential.claims = [{ pointer: '/exp', minus: 'iat', maximum: 300 }]; }],
  // What the storage must advertise (since format 0.20.0).
  'empty prereqs': [advertised, t => { t.prereqs = {}; }],
  'empty advertises': [advertised, t => { t.prereqs.advertises = {}; }],
  'advertises with an unknown key': [advertised, t => { t.prereqs.advertises.services = ['TypeSearchService']; }],
  'advertised type in lower case': [advertised, t => { t.prereqs.advertises.service = ['typeSearchService']; }],
  'advertised item naming two more members': [advertised, t => { t.prereqs.advertises.service = [{ type: 'NotificationService', subscriptionType: 'WebhookSubscription', conformsTo: 'https://www.w3.org/ns/lws#AccessProfile' }]; }],
  'advertised item without a type': [advertised, t => { t.prereqs.advertises.service = [{ subscriptionType: 'WebhookSubscription' }]; }],
  'advertised member that is a number': [advertised, t => { t.prereqs.advertises.capability = [{ type: 'MoveResource', preservesIdentifier: 1 }]; }],
  // Paged steps (format 0.13.0).
  'pages of one': [flow, t => { t.steps[0].pages = 1; }],
  'pages that is not a number': [flow, t => { t.steps[0].pages = 'all'; }],
  // A rule's drive (format 0.16.0, OBSERVATION.md section 12).
  'empty drive': [rule, t => { t.drive = []; }],
  'drive step with an operation of lws-driver/1': [rule, t => { t.drive = [{ op: 'linkset_url', args: { url: '${storage}' } }]; }],
  'drive step that shuts the adapter down': [rule, t => { t.drive = [{ op: 'shutdown' }]; }],
  'drive step of two kinds': [rule, t => { t.drive = [{ op: 'read', args: { url: '${storage}' }, startTask: true }]; }],
  'drive step with an unknown key': [rule, t => { t.drive = [{ op: 'read', args: { url: '${storage}' }, expect: { status: 200 } }]; }],
  'startTask that is false': [rule, t => { t.drive = [{ startTask: false }]; }],
  'waitSeconds of a minute': [rule, t => { t.drive = [{ waitSeconds: 60 }]; }],
  'drive capture with a dotted name': [rule, t => { t.drive = [{ op: 'create_container', args: { parent: '${storage}' }, capture: { 'drive.container': '/location' } }]; }],
  'drive capture that is not a JSON Pointer': [rule, t => { t.drive = [{ op: 'create_container', args: { parent: '${storage}' }, capture: { box: 'location' } }]; }],
  'allowStatus with a reason phrase': [rule, t => { t.drive = [{ op: 'read', args: { url: '${storage}' }, allowStatus: ['Not Found'] }]; }],
  // Media variables (format 0.18.0, EXECUTION.md section 3).
  'malformed template in accept': [flow, t => { t.steps[0].request.accept = '${media.lws'; }],
  'malformed template in a request contentType': [flow, t => { t.steps[0].request.contentType = '${media.lws'; }],
  'response contentType naming a capture': [flow, t => { t.steps[0].response.contentType = '${created}'; }],
  'response contentType with parameters': [flow, t => { t.steps[0].response.contentType = 'application/ld+json; profile="https://www.w3.org/ns/lws/v1"'; }],
  'rdfIsomorphicWith naming a capture': [flow, t => { t.steps[0].response.rdfIsomorphicWith = '${created}'; }],
  // A collection of one, and alternatives among header fields (format 0.27.0).
  'asArray that is false': [flow, t => { t.steps[0].response.json = [{ pointer: '/a', asArray: false, count: 1 }]; }],
  'asArray with nothing that reads a collection': [flow, t => { t.steps[0].response.json = [{ pointer: '/a', asArray: true, exists: true }]; }],
  'header alternatives with one': [flow, t => { t.steps[0].response.otherHeaders = [{ anyOf: [{ headerName: 'Vary', present: true }] }]; }],
  'header alternatives beside a header': [flow, t => { t.steps[0].response.otherHeaders = [{ headerName: 'Vary', anyOf: [{ headerName: 'Vary', present: true }, { headerName: 'Vary', present: false }] }]; }],
  'header alternative that captures': [flow, t => { t.steps[0].response.otherHeaders = [{ anyOf: [{ headerName: 'Vary', present: true }, { headerName: 'Location', capture: 'x' }] }]; }],
  // What a poll that runs out of time says (format 0.28.0).
  'poll that ends failed by name': [flow, t => { t.steps[0].poll = { within: 30, every: 2, otherwise: 'failed' }; }],
  'poll that ends inapplicable': [flow, t => { t.steps[0].poll = { within: 30, every: 2, otherwise: 'inapplicable' }; }],
  'client rule in an area of its own': [rule, t => { t.area = 'grants'; }],
  'client rule expecting a media variable': [rule, t => { t.expect.contentType = '${media.lws}'; }],
};
let accepted = 0;
for (const [label, [pred, mutate]] of Object.entries(controls)) {
  const ok = control(pred, mutate);
  if (ok) accepted++;
  console.log(`control ${label}: ${ok ? 'ACCEPTED (bad)' : 'rejected (good)'}`);
}
console.log(`${Object.keys(controls).length} negative controls, ${accepted} wrongly accepted`);
process.exitCode = bad || accepted ? 1 : 0;
