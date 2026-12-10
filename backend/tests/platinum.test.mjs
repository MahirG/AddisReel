import { test } from 'node:test';
import assert from 'node:assert/strict';
import { wizardScript } from '../wizard.js';
import { readFileSync } from 'node:fs';

test('Studio wizard compiles and uses existing-cover checks before auto artwork', () => {
  assert.doesNotThrow(() => new Function(wizardScript));
  assert.match(wizardScript, /if\(!series \|\| series\.poster_key/);
  assert.match(wizardScript, /recheck\.series/);
  assert.match(wizardScript, /await uploadMp4\(f,n\)/);
  assert.match(wizardScript, /wRights.*checked/);
});

test('Viewer uses authoritative published episode numbers and retains stream-key protection', () => {
  const source=readFileSync(new URL('../../app/src/main/java/et/addisreel/app/MainActivity.kt', import.meta.url),'utf8');
  assert.ok(source.includes('fetchEpisodeNumbers'));
  assert.ok(source.includes('items(episodeNumbers)'));
  assert.ok(source.includes('it.first == streamKey'));
  assert.ok(source.includes('remember(catalog)'));
});
