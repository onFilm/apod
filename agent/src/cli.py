"""Command-line interface for the APOD Agent."""

from __future__ import annotations

from .agent import APODAgent


def main() -> None:
    agent = APODAgent()
    print("APOD Agent running! Commands: 'more', 'clear', 'quit'\n")

    while True:
        try:
            user_input = input("You: ").strip()
            lowered = user_input.lower()
            if lowered in {"quit", "exit", "q"}:
                break
            if lowered == "clear":
                agent.clear_history()
                print("Memory cleared")
                continue
            if not user_input:
                continue

            if lowered == "more":
                result = agent.get_more()
            else:
                result = agent.query(user_input)

            if result["success"]:
                print(f"\nFound {result['count']} result(s) (intent: {result['intent']})")
                for idx, item in enumerate(result["results"], 1):
                    print(f"\n{idx}. {item['title']} ({item['date']})")
                    print(f"   {item['explanation']}")
                    if item.get("url"):
                        print(f"   Image: {item['url']}")
            elif result.get("clarification"):
                print(f"\n{result['question']}")
            else:
                print(f"\nError: {result['error']}")
                if result.get("suggestion"):
                    print(f"Hint: {result['suggestion']}")
            print("\n" + "-" * 60 + "\n")
        except KeyboardInterrupt:
            break


if __name__ == "__main__":
    main()
