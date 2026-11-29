"""Verify the built module and either pinned LINE sample using Android SDK tools."""
import argparse
import hashlib
import json
import re
import struct
import subprocess
import zipfile
from datetime import datetime, timedelta, timezone
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk-tools", type=Path, required=True, help="SDK build-tools directory")
    parser.add_argument("--module", type=Path, required=True)
    parser.add_argument("--sample", type=Path, required=True, help="Original pinned LINE base.apk")
    parser.add_argument("--output", type=Path, default=Path("docs/verification/v0.5.0.json"))
    parser.add_argument("--version-name", default="0.5.0-alpha")
    parser.add_argument("--version-code", default="14")
    args = parser.parse_args()
    checks = []

    def check(condition, name):
        if not condition:
            raise AssertionError(name)
        checks.append(name)

    def aapt(*command):
        result = subprocess.run([str(args.sdk_tools / "aapt2.exe"), *map(str, command)],
                                capture_output=True, encoding="utf-8", errors="replace", check=True)
        return result.stdout

    manifest = aapt("dump", "xmltree", args.module, "--file", "AndroidManifest.xml")
    badging = aapt("dump", "badging", args.module)
    resources = aapt("dump", "resources", args.module)
    check("package: name='tw.orstudio.cleverline'" in badging, "Module package")
    check(f"versionCode='{args.version_code}'" in badging
          and f"versionName='{args.version_name}'" in badging, "Module version")
    check(re.search(r"(?:minSdkVersion|sdkVersion):'28'", badging)
          and "targetSdkVersion:'36'" in badging, "SDK contract")
    for tag in ("activity", "activity-alias", "service", "receiver", "provider", "uses-permission"):
        check(not re.search(r"E: " + tag + r"(?:\s|$)", manifest), "No " + tag)
    check("android.intent.action.MAIN" not in manifest and "android.intent.category.LAUNCHER" not in manifest,
          "No external launcher")
    for metadata in ("xposedmodule", "xposeddescription", "xposedminversion", "xposedscope"):
        check(metadata not in manifest, "Legacy metadata removed: " + metadata)
    with zipfile.ZipFile(args.module) as module:
        check("assets/xposed_init" not in module.namelist(), "Legacy entry removed")
        check(module.read("META-INF/xposed/java_init.list").decode().strip() == "tw.orstudio.cleverline.ModuleEntry", "API 102 entry")
        check(module.read("META-INF/xposed/scope.list").decode().strip() == "jp.naver.line.android", "API 102 scope")
        properties = dict(line.split("=", 1) for line in module.read("META-INF/xposed/module.prop").decode().splitlines() if "=" in line)
        check(properties.get("minApiVersion") == "102" and properties.get("targetApiVersion") == "102", "Minimum and target API 102")
        check(properties.get("staticScope") == "true" and properties.get("autoHotReload") == "false", "Static scope and restart lifecycle")
        classes = set()
        module_dex = []
        for name in module.namelist():
            if re.fullmatch(r"classes\d*\.dex", name):
                data = module.read(name)
                module_dex.append(data)
                classes.update(dex_classes(data))
        check(all(any(icon.encode() in data for data in module_dex)
                  for icon in ("camera_slider_beauty_eye", "camera_ic_ocr_instant_on"))
              and not any(old in data for old in (b"chat_tab_ui_header_plusmenu_mark_read", b"chat_ui_context_unsend") for data in module_dex),
              "Selected privacy badge icons compiled; previous badge icons removed")
        for cls in ("ModuleEntry", "LineIdentity", "LabsSettings", "CleverLineSettings", "ConstraintAnchor",
                    "HomeFeature", "HomeRules", "HomeCleaner", "LypCleaner", "ChatPrivacySettings",
                    "ChatPrivacyModule", "ReadReceiptBlocker", "UnsendBlocker", "ChatPrivacyControls", "UnsendPolicy",
                    "RecallStore", "RecallMarker", "ChatPrivacyMenu", "PremiumMessageSettings", "PremiumMessageHooks", "ReplyReadState", "ReplyReadTickets",
                    "ReplyReadHooks", "ChatListPrivacyBadges", "ComposeBadgeList", "ComposePrivacyBadges", "ComposeBadgeFactory", "ChatListPrivacyMenu", "Hooks", "HookCall", "HostBuild", "ReadTransportResolver", "HostContract", "SemanticRuntime", "DexKitCandidates"):
            check("Ltw/orstudio/cleverline/" + cls + ";" in classes, "Compiled class " + cls)
        check("Ltw/orstudio/cleverline/HostSymbols;" not in classes,
              "Historical obfuscated-name table excluded from module")
        for cls in ("SemanticRules", "NativeRules", "ComposeRules", "DexGraph", "RegisterFlow", "StringRoles", "BindingCodec", "ResolutionBus", "LambdaCapture"):
            check("Ltw/orstudio/cleverline/resolver/" + cls + ";" in classes, "Compiled resolver " + cls)
        check(not any(name.startswith("Lde/robv/android/xposed/") for name in classes), "Xposed API not bundled")
        check(not any(name.startswith("Landroidx/") for name in classes), "Host AndroidX not bundled")
        check(not any(name.startswith("Lio/github/libxposed/api/") for name in classes), "Modern API not bundled")
        check(not any(b"Lde/robv/android/xposed/" in data for data in module_dex), "No legacy API references")
        check("Lorg/luckypray/dexkit/DexKitBridge;" in classes, "DexKit packaged")
        check("Lkotlin/jvm/internal/Intrinsics;" in classes, "Kotlin runtime packaged")
        for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64"):
            check("lib/" + abi + "/libdexkit.so" in module.namelist(), "DexKit native ABI " + abi)

    sample_badging = aapt("dump", "badging", args.sample)
    check("package: name='jp.naver.line.android'" in sample_badging, "Sample package")
    known_samples = {
        "26.18.2": (261820153, "5432c8ad902609b4ce4773d834206da63f5c441610346bec0249235116b2e4c5"),
        "26.17.0": (261700167, "f088d7dde3b7d1768b2cbfddcc404d156ca85d84eddbe3c6d11ba246672b3c9c"),
        "26.17.1": (261710173, "3b5768588d3c67365e47412989d0c6b39edb16657adf65fb80a180f58fc8e503"),
        "26.7.0": (260700162, "460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13"),
    }
    version_match = re.search(r"versionName='([^']+)'", sample_badging)
    sample_version = version_match.group(1) if version_match else ""
    check(sample_version in known_samples, "Sample version")
    sample_code, expected_sha = known_samples[sample_version]
    check(f"versionCode='{sample_code}'" in sample_badging, "Sample version code")
    sample_sha = sha256(args.sample)
    check(sample_sha == expected_sha, "Original sample SHA256")
    sample_resources = aapt("dump", "resources", args.sample)

    def resource_id(kind, name):
        match = re.search(r"resource (0x[0-9a-f]+) " + re.escape(kind + "/" + name) + r"\b", sample_resources)
        check(match is not None, "Host resource " + kind + "/" + name)
        return match.group(1)

    ids = {name: resource_id("id", name) for name in (
        "setting_list", "header_barrier", "setting_title", "setting_description", "setting_switch",
        "setting_title_accessibility_wrapper", "header_title", "header_up_button",
        "header_up_button_bg", "header_left_padding", "fallback_header_background",
        "chat_ui_main_header", "far_left_header_button", "left_header_button",
        "header_button_layout", "header_button_text", "header_button_img")}
    resource_id("layout", "line_user_settings_fragment")
    resource_id("layout", "line_user_settings_lab_feature_item")
    layout = xml_nodes(aapt("dump", "xmltree", args.sample, "--file", "res/layout/line_user_settings_fragment.xml"))
    row = xml_nodes(aapt("dump", "xmltree", args.sample, "--file", "res/layout/line_user_settings_lab_feature_item.xml"))

    def by_id(nodes, name):
        matches = [node for node in nodes if node["attrs"].get("id") == "@" + ids[name]]
        check(len(matches) == 1, "Unique XML view " + name)
        return matches[0]

    listing = by_id(layout, "setting_list")
    header = by_id(layout, "header_barrier")
    check(layout[0]["tag"] == "androidx.constraintlayout.widget.ConstraintLayout", "Native root ConstraintLayout")
    check(listing["tag"] == "androidx.recyclerview.widget.RecyclerView", "Native list RecyclerView")
    check(listing["parent"] == header["parent"] == 0, "List and header are root children")
    check(listing["attrs"].get("layout_constraintTop_toBottomOf") == "@" + ids["header_barrier"], "List top XML anchor")
    check(listing["attrs"].get("layout_constraintBottom_toBottomOf") == "0", "List bottom XML anchor")
    check(listing["attrs"].get("layout_height") == "0.000000dp", "List uses match constraints")
    title = by_id(row, "setting_title")
    description = by_id(row, "setting_description")
    toggle = by_id(row, "setting_switch")
    wrapper = by_id(row, "setting_title_accessibility_wrapper")
    check(row[0]["attrs"].get("layout_width") == "-1" and row[0]["attrs"].get("layout_height") == "-2", "Native row sizing")
    check(description["parent"] == wrapper["parent"] == 0, "Native description/title row hierarchy")
    check(title["parent"] == toggle["parent"] == row.index(wrapper), "Native title/check hierarchy")
    check(title["tag"] == description["tag"] == "TextView", "Native text view types")
    check(toggle["tag"] == "CheckedTextView" and "checkMark" in toggle["attrs"], "Native check mark")
    for color in ("primaryText", "septenaryNeutralFill", "primaryBackground", "primaryInverseFill"):
        block = re.search(r"resource [^\n]+ color/" + color + r"\n(.*?)(?=\n    resource|\Z)", sample_resources, re.S)
        check(block is not None and "(night)" in block.group(1), "Native night resource " + color)

    background = resource_id("color", "primaryBackground")
    check(layout[0]["attrs"].get("background") == "@" + background, "Labs uses LINE surface color")
    resource_id("layout", "common_header")
    resource_id("string", "access_back")
    resource_id("dimen", "header_up_button_left_padding_new_design")
    header_nodes = xml_nodes(aapt("dump", "xmltree", args.sample, "--file", "res/layout/common_header.xml"))
    header_title = by_id(header_nodes, "header_title")
    back = by_id(header_nodes, "header_up_button")
    back_wrapper = by_id(header_nodes, "header_up_button_bg")
    by_id(header_nodes, "header_left_padding")
    surface = by_id(header_nodes, "fallback_header_background")
    check(header_title["tag"] == "jp.naver.line.android.common.view.header.SingleLineDoubleTextVIew",
          "Native header title class")
    check(back["tag"] == "jp.naver.line.android.common.view.TintableDImageView",
          "Native header back image class")
    check(back["parent"] == header_nodes.index(back_wrapper), "Native back button hierarchy")
    check(back["attrs"].get("srcCompat") == "@" + resource_id("drawable", "navi_top_back"),
          "Native header has back arrow")
    check(back["attrs"].get("srcTintColor") == "@" + resource_id("color", "primaryInverseFill"),
          "Native arrow follows LINE palette")
    check(surface["attrs"].get("background") == "@" + background, "Header uses LINE surface color")

    resource_id("layout", "chat_ui_history_main")
    chat_nodes = xml_nodes(aapt("dump", "xmltree", args.sample, "--file", "res/layout/chat_ui_history_main.xml"))
    chat_header = by_id(chat_nodes, "chat_ui_main_header")
    check(chat_header["tag"] == "com.linecorp.line.chat.ui.resources.message.header.ChatHistoryHeader",
          "Actual chat layout uses the verified native header")
    for slot_name in ("far_left_header_button", "left_header_button"):
        slot = by_id(header_nodes, slot_name)
        check(slot["tag"] == "jp.naver.line.android.common.view.header.HeaderButton",
              "Native chat action slot " + slot_name)
    for name in ("text_with_icon_layout", "title", "icon", "chat_ui_row_timestamp"):
        ids[name] = resource_id("id", name)
    resource_id("string", "chatmenu_mainlist_button_othersettings")
    resource_id("drawable", "chatmenu_ic_lock")
    resource_id("layout", "chathistory_menu_text_with_icon_item")
    menu_row = xml_nodes(aapt("dump", "xmltree", args.sample, "--file",
                              "res/layout/chathistory_menu_text_with_icon_item.xml"))
    menu_root = by_id(menu_row, "text_with_icon_layout")
    menu_title = by_id(menu_row, "title")
    menu_icon = by_id(menu_row, "icon")
    check(menu_root["tag"] == "androidx.constraintlayout.widget.ConstraintLayout", "Native menu row root")
    check(menu_title["tag"] == "TextView" and menu_icon["tag"] == "ImageView", "Native menu title/icon types")
    check(menu_title["parent"] == menu_icon["parent"] == 0, "Native menu title/icon hierarchy")
    check(menu_root["attrs"].get("layout_width") == "-1", "Native menu row width")
    resource_id("layout", "chat_ui_row_layout_receive_horizontal_metadata")
    metadata = xml_nodes(aapt("dump", "xmltree", args.sample, "--file",
                              "res/layout/chat_ui_row_layout_receive_horizontal_metadata.xml"))
    timestamp = by_id(metadata, "chat_ui_row_timestamp")
    check(timestamp["tag"] == "TextView", "Native message timestamp is TextView")
    check(timestamp["attrs"].get("layout_width") == timestamp["attrs"].get("layout_height") == "-2",
          "Native timestamp wraps annotation content")
    resource_id("layout", "common_header_buttonview")
    button_nodes = xml_nodes(aapt("dump", "xmltree", args.sample, "--file", "res/layout/common_header_buttonview.xml"))
    button_root = by_id(button_nodes, "header_button_layout")
    button_label = by_id(button_nodes, "header_button_text")
    button_image = by_id(button_nodes, "header_button_img")
    check(button_root["attrs"].get("visibility") == "2", "Unused native action defaults to gone")
    check(button_label["tag"] == "TextView" and button_label["parent"] == button_nodes.index(button_root),
          "Native header label belongs to action container")
    check(button_image["parent"] == button_nodes.index(button_root), "Native action icon belongs to same container")

    for name in ("unread_alert_container", "unread_message_count"):
        ids[name] = resource_id("id", name)
    resource_id("layout", "chatlist_date_alert")
    alerts = xml_nodes(aapt("dump", "xmltree", args.sample, "--file", "res/layout/chatlist_date_alert.xml"))
    alert = by_id(alerts, "unread_alert_container")
    count = by_id(alerts, "unread_message_count")
    check(alert["tag"] == "FrameLayout" and count["tag"] == "TextView", "Native unread container/count types")
    check(count["parent"] == alerts.index(alert), "Native count is direct child of unread container")
    check(alert["attrs"].get("layout_width") == alert["attrs"].get("layout_height") == "-2",
          "Native unread container wraps expanded badge strip")
    check("background" in count["attrs"] and "textColor" in count["attrs"], "Native badge palette available")
    check(any(node["tag"].endswith(".Barrier") and "unread_alert_container" in
              node["attrs"].get("constraint_referenced_ids", "") for node in alerts),
          "Native text barrier follows unread container width")
    for name in ("camera_slider_beauty_eye", "camera_ic_ocr_instant_on"):
        resource_id("drawable", name)
    resource_id("color", "quaternaryNeutralFill")
    resource_id("color", "primaryFill")

    content = {}
    with zipfile.ZipFile(args.sample) as sample:
        for name in sorted(sample.namelist()):
            if re.fullmatch(r"classes\d*\.dex|AndroidManifest\.xml|resources\.arsc", name):
                content[name] = hashlib.sha256(sample.read(name)).hexdigest()
    result = {
        "time": datetime.now(timezone(timedelta(hours=8), "Asia/Taipei")).isoformat(),
        "module": {"file": args.module.name, "sha256": sha256(args.module)},
        "line": {"versionName": sample_version, "versionCode": sample_code, "sha256": sample_sha, "contentSha256": content},
        "assertionCount": len(checks), "checks": checks,
        "boundary": "Static evidence only; device injection, UI, persistence and future LINE versions remain unverified."
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"PASS: {len(checks)} sample/resource/module APK assertions")


def sha256(path):
    with path.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()


def dex_classes(data):
    def u32(offset):
        return struct.unpack_from("<I", data, offset)[0]

    strings = u32(0x3C)
    types = u32(0x44)
    count, start = struct.unpack_from("<II", data, 0x60)
    for index in range(count):
        type_index = u32(start + index * 32)
        string_index = u32(types + type_index * 4)
        offset = u32(strings + string_index * 4)
        while data[offset] & 0x80:
            offset += 1
        offset += 1
        end = data.index(b"\0", offset)
        yield data[offset:end].decode("utf-8", errors="replace")


def xml_nodes(text):
    nodes = []
    stack = []
    current = None
    for line in text.splitlines():
        match = re.match(r"(\s*)E: ([^ ]+)", line)
        if match:
            indent = len(match.group(1))
            while stack and stack[-1][0] >= indent:
                stack.pop()
            current = {"tag": match.group(2), "attrs": {}, "parent": stack[-1][1] if stack else None}
            nodes.append(current)
            stack.append((indent, len(nodes) - 1))
        elif current is not None:
            match = re.match(r"\s*A: (?:.*:)?(\w+)\(0x[0-9a-f]+\)=(.*)", line)
            if match:
                current["attrs"][match.group(1)] = match.group(2)
    return nodes


if __name__ == "__main__":
    main()
