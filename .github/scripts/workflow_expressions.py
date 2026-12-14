"""Offline tests of the small Actions expression subset used by the CI gates."""

from collections import deque
import json
from pathlib import Path
import re
import subprocess


def load_workflow(path):
    # Psych parses the unquoted YAML 1.1 key 'on' as true.
    source = """
        doc = YAML.safe_load(STDIN.read)
        doc['on'] = doc.delete(true) if doc.key?(true)
        puts JSON.generate(doc)
    """
    return json.loads(subprocess.check_output(
        ["ruby", "-ryaml", "-rjson", "-e", source], input=Path(path).read_bytes(),
    ))


_TOKEN = re.compile(r"'(?:''|[^'])*'|[a-zA-Z_][\w.-]*(?:\(\))?|&&|\|\||==|!=|\S")
_PRECEDENCE = {"||": 1, "&&": 2, "==": 3, "!=": 3}


def evaluate(expression, context, *, success=True, cancelled=False):
    """Read only typed inputs and status functions. Context keys are complete dotted names."""
    expression = expression.strip()
    if expression.startswith("${{") and expression.endswith("}}"):
        expression = expression[3:-2]
    tokens = deque(_TOKEN.findall(expression))
    status = {"always()": True, "cancelled()": cancelled, "success()": success and not cancelled}
    implicit_success = status.keys().isdisjoint(tokens)

    def parse(priority=0):
        token = tokens.popleft()
        if token == "(":
            left = parse()
            if tokens.popleft() != ")":
                raise ValueError(f"Unmatched parenthesis in {expression}")
        elif token == "!":
            left = not parse(4)
        elif token.startswith("'") and len(token) >= 2:
            left = token[1:-1].replace("''", "'")
        elif token in status:
            left = status[token]
        elif token in ("true", "false"):
            left = token == "true"
        else:
            left = context[token]

        while tokens and _PRECEDENCE.get(tokens[0], -1) >= priority:
            operator = tokens.popleft()
            right = parse(_PRECEDENCE[operator] + 1)
            if operator == "&&":
                left = left and right
            elif operator == "||":
                left = left or right
            else:
                # Actions ignores case. Reject coercions outside this test subset.
                if type(left) is not type(right):
                    raise ValueError(f"Mixed types in {expression}")
                equal = left.casefold() == right.casefold() if isinstance(left, str) else left == right
                left = equal if operator == "==" else not equal
        return left

    result = parse()
    if tokens:
        raise ValueError(f"Unsupported tokens in {expression}")
    return (not implicit_success or status["success()"]) and result
