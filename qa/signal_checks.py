"""Run the additional checks on the already launched player."""
import runtime, supplement
result = supplement.run(runtime, timer=True)
assert result["complete"] and all(c["status"] in {"pass","passed","skip"} for c in result["checks"]), result
