"""When the nightly workflow makes a release, and under which name."""
import unittest

import support  # noqa: F401
from plan import plan

VERSION = '2026.12.25.161-f2580048'
OTHER = 'v2026.12.25.154-0d6c4616'


class Plan(unittest.TestCase):
    def check(self, want, tags=(), published=(), changed=False):
        asked = []
        got = plan(VERSION, list(tags), list(published), lambda tag: asked.append(tag) or changed)
        self.assertEqual(got, want)
        return asked

    def test_new_plugin(self):
        self.check('v' + VERSION)
        self.check('v' + VERSION, tags=[OTHER], published=[OTHER])

    def test_nothing_new(self):
        self.assertEqual(self.check('', tags=['v' + VERSION], published=['v' + VERSION, OTHER]), ['v' + VERSION])

    def test_new_app(self):
        self.check('v%s-2' % VERSION, tags=['v' + VERSION], published=['v' + VERSION], changed=True)

    def test_compares_with_the_last_one(self):
        ours = ['v' + VERSION, 'v%s-2' % VERSION, 'v%s-10' % VERSION]
        self.assertEqual(self.check('', tags=ours, published=ours), ['v%s-10' % VERSION])
        self.check('v%s-11' % VERSION, tags=ours, published=ours, changed=True)

    def test_tag_without_a_release(self):
        self.check('v%s-2' % VERSION, tags=['v' + VERSION])

    def test_similar_versions(self):
        self.check('v' + VERSION, tags=['v2026.12.25.161-f2580048a', 'v2026x12.25.161-f2580048'])


if __name__ == '__main__':
    unittest.main()
