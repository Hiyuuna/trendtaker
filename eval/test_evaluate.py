import unittest

from evaluate import lower_median, ndcg_at_k, reciprocal_rank


class MetricsTest(unittest.TestCase):

    grades = {"agent-framework": 2, "agent-tools": 1, "todo-app": 0}

    def test_example_in_search_evaluation_doc(self):
        a = ["agent-framework", "agent-tools", "todo-app"]
        b = ["todo-app", "agent-framework", "agent-tools"]
        self.assertAlmostEqual(ndcg_at_k(a, self.grades), 1.00, places=2)
        self.assertAlmostEqual(ndcg_at_k(b, self.grades), 0.66, places=2)
        self.assertEqual(reciprocal_rank(a, self.grades), 1.0)
        self.assertEqual(reciprocal_rank(b, self.grades), 0.5)

    def test_unjudged_repo_counts_as_zero(self):
        self.assertEqual(reciprocal_rank(["unknown", "agent-tools"], self.grades), 0.5)

    def test_no_relevant_repo_gives_zero(self):
        self.assertEqual(ndcg_at_k(["todo-app"], {"todo-app": 0}), 0.0)
        self.assertEqual(reciprocal_rank(["todo-app"], {"todo-app": 0}), 0.0)

    def test_only_top_k_counts(self):
        ranked = [f"x{i}" for i in range(10)] + ["agent-framework"]
        self.assertEqual(reciprocal_rank(ranked, self.grades), 0.0)

    def test_lower_median_takes_lower_middle_on_ties(self):
        self.assertEqual(lower_median([0, 2, 2, 1]), 1)
        self.assertEqual(lower_median([2, 2, 0]), 2)


if __name__ == "__main__":
    unittest.main()
