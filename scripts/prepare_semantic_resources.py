"""Read resource IDs from an original LINE APK for the offline semantic verifier."""
import argparse
import re
import subprocess
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--aapt2', type=Path, required=True)
    parser.add_argument('--sample', type=Path, required=True)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    output = args.output or args.sample.parent / 'semantic-resources.properties'
    dump = subprocess.run([str(args.aapt2), 'dump', 'resources', str(args.sample)],
                          capture_output=True, encoding='utf-8', check=True).stdout
    names = ('id/chat_ui_row_timestamp', 'id/unread_message_count', 'id/unread_alert_container',
             'layout/chathistory_menu_text_with_icon_item', 'layout/fragment_chat_history_menu',
             'string/chatmenu_mainlist_button_othersettings')
    lines = []
    for name in names:
        values = set(re.findall(r'resource (0x[0-9a-f]+) ' + re.escape(name) + r'\b', dump))
        if len(values) != 1:
            raise ValueError(f'Resource {name} has {len(values)} IDs; cannot prepare this fixture')
        lines.append(f'{name}={values.pop()}\n')
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(''.join(lines), encoding='utf-8')
    print(f'Prepared {len(lines)} current-APK resource IDs: {output}')


if __name__ == '__main__':
    main()
