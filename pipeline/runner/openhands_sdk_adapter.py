"""Optional SDK adapter for the existing deterministic runner; not a Cloud REST client.
Run inside an isolated trusted workspace with OpenHands SDK/tools installed.
"""
import os
from pathlib import Path


def main():
    from openhands.sdk import LLM, Agent, Conversation, Tool
    from openhands.tools.file_editor import FileEditorTool
    from openhands.tools.terminal import TerminalTool
    root = Path(os.environ["PIPELINE_ROOT"]).resolve()
    role = os.environ["PIPELINE_ROLE"]
    if role not in {"coder", "reviewer", "code-reviewer", "ux-reviewer"}:
        raise ValueError("Invalid role")
    skill = {"coder":"coding-agent", "reviewer":"qa-reviewer", "code-reviewer":"code-reviewer", "ux-reviewer":"ux-ui-expert"}[role]
    instructions = (root / ".agents/skills/shared-protocol/SKILL.md").read_text() + "\n" + (root / f".agents/skills/{skill}/SKILL.md").read_text()
    prompt = Path(os.environ["PIPELINE_PROMPT_FILE"]).read_text()
    kwargs = {"model": os.environ["LLM_MODEL"], "api_key": os.environ["LLM_API_KEY"]}
    if os.getenv("LLM_BASE_URL"):
        kwargs["base_url"] = os.environ["LLM_BASE_URL"]
    llm = LLM(**kwargs)
    agent = Agent(llm=llm, tools=[Tool(name=TerminalTool.name), Tool(name=FileEditorTool.name)])
    conversation = Conversation(agent=agent, workspace=str(root))
    conversation.send_message(instructions + "\n\n" + prompt)
    conversation.run()
    if not Path(os.environ["PIPELINE_REPORT_FILE"]).is_file():
        raise RuntimeError("Agent did not write the required report")


if __name__ == "__main__":
    main()
