import { test } from 'node:test';
import { execFileSync } from 'node:child_process';

test('HyperEncode processor regression suite', () => {
  execFileSync('python', ['-m', 'unittest', 'discover', '-s', 'tools/processor', '-p', 'test_processor.py'], { stdio: 'pipe' });
});
