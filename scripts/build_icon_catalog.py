#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
LINE Native Icon Catalog Generator for CleverLine
Extracts all drawables from LINE 26.17.0 and 26.7.0 APKs and resource dumps,
converts Android VectorDrawables to SVG (including vector child gradients and unique ID scoping),
extracts raster icons, reclassifies zero-path animated vectors as non-standalone,
and generates a self-contained offline browsable HTML catalog with isolated Data URI previews.
"""

import argparse
import base64
import json
import os
import re
import struct
import sys
import time
import zipfile
from collections import Counter

def parse_string_pool(data, offset):
    chunk_type, header_size, chunk_size, string_count, style_count, flags, strings_start, styles_start = struct.unpack_from("<HHIIIIII", data, offset)
    is_utf8 = bool(flags & (1 << 8))
    offsets = struct.unpack_from(f"<{string_count}I", data, offset + header_size)
    strings_base = offset + strings_start
    strings = []
    for off in offsets:
        str_offset = strings_base + off
        if is_utf8:
            def length8(idx):
                first = data[idx]
                if first & 0x80:
                    return ((first & 0x7f) << 8) | data[idx + 1], idx + 2
                return first, idx + 1
            _, idx = length8(str_offset)  # UTF-16 code-unit count precedes byte count.
            u8len, idx = length8(idx)
            strings.append(data[idx:idx + u8len].decode("utf-8", errors="replace"))
        else:
            u16len = struct.unpack_from("<H", data, str_offset)[0]
            idx = str_offset + 2
            if u16len & 0x8000:
                u16len = ((u16len & 0x7fff) << 16) | struct.unpack_from("<H", data, idx)[0]
                idx += 2
            strings.append(data[idx:idx + u16len * 2].decode("utf-16le", errors="replace"))
    return strings, offset + chunk_size

def parse_axml_tree(data):
    if len(data) < 8:
        return None
    root_type, root_header_size, root_size = struct.unpack_from("<HHI", data, 0)
    if root_type != 0x0003:
        return None
    strings = []
    offset = root_header_size
    root = None
    stack = []
    while offset < len(data):
        chunk_type, header_size, chunk_size = struct.unpack_from("<HHI", data, offset)
        if chunk_size <= 0:
            break
        if chunk_type == 0x0001:
            strings, _ = parse_string_pool(data, offset)
        elif chunk_type == 0x0102:
            ns_idx, name_idx, attr_start, attr_size, attr_count, id_idx, class_idx, style_idx = struct.unpack_from("<IIHHHHHH", data, offset + 16)
            elem_name = strings[name_idx] if name_idx < len(strings) else f"name_{name_idx}"
            elem = {"tag": elem_name, "attrs": {}, "children": []}
            for i in range(attr_count):
                a_off = offset + 16 + attr_start + i * attr_size
                a_ns, a_name, a_val, a_size, a_res0, a_type, a_data = struct.unpack_from("<IIIHBB I", data, a_off)
                attr_name = strings[a_name] if a_name < len(strings) else f"attr_{a_name}"
                val_str = strings[a_val] if (a_val != 0xFFFFFFFF and a_val < len(strings)) else None
                if val_str is None and a_type == 0x03 and a_data < len(strings):
                    val_str = strings[a_data]
                elem["attrs"][attr_name] = {"type": a_type, "data": a_data, "str": val_str}
            if not root:
                root = elem
            if stack:
                stack[-1]["children"].append(elem)
            stack.append(elem)
        elif chunk_type == 0x0103:
            if stack:
                stack.pop()
        offset += chunk_size
    return root

def decode_color(attr_dict, color_table=None):
    if not attr_dict:
        return None
    a_type = attr_dict["type"]
    a_data = attr_dict["data"]
    if 0x1c <= a_type <= 0x1f:
        a = (a_data >> 24) & 0xFF
        r = (a_data >> 16) & 0xFF
        g = (a_data >> 8) & 0xFF
        b = a_data & 0xFF
        if a == 255:
            return f"#{r:02x}{g:02x}{b:02x}"
        elif a == 0:
            return "none"
        else:
            return f"rgba({r},{g},{b},{a/255:.3f})"
    elif a_type == 0x01:
        ref_id = f"0x{a_data:08x}"
        if ref_id == "0x0106000b":
            return "#ffffff"
        elif ref_id == "0x0106000c":
            return "#000000"
        elif ref_id == "0x0106000d":
            return "none"
        if color_table and ref_id in color_table:
            return color_table[ref_id]
        return None
    elif attr_dict.get("str"):
        s = attr_dict["str"]
        if s.startswith("#"):
            return s
    return None

def decode_float_or_dim(attr_dict):
    if not attr_dict:
        return None
    a_type = attr_dict["type"]
    a_data = attr_dict["data"]
    if a_type == 0x04:
        return struct.unpack("<f", struct.pack("<I", a_data))[0]
    elif a_type == 0x10:
        return float(a_data)
    elif a_type == 0x05:
        radix_mult = [1.0, 1.0 / (1 << 7), 1.0 / (1 << 15), 1.0 / (1 << 23)][(a_data >> 4) & 0x3]
        mantissa = struct.unpack("<i", struct.pack("<I", a_data))[0] >> 8
        return mantissa * radix_mult
    elif attr_dict.get("str"):
        m = re.match(r"^([0-9.]+)", attr_dict["str"])
        if m:
            return float(m.group(1))
    return None

def resolve_gradient_element(z_apk, grad_file_path, grad_id, color_table):
    if not grad_file_path or not z_apk:
        return None
    try:
        raw = z_apk.read(grad_file_path)
        tree = parse_axml_tree(raw)
        if not tree or tree["tag"] != "gradient":
            return None
        attrs = tree["attrs"]
        g_type = attrs.get("type", {}).get("data", 0)
        stops = []
        for c in tree["children"]:
            if c["tag"] == "item":
                col = decode_color(c["attrs"].get("color"), color_table) or "#000000"
                off = decode_float_or_dim(c["attrs"].get("offset")) or 0.0
                stops.append(f'<stop offset="{off:.3f}" stop-color="{col}"/>')
        stops_str = "".join(stops)
        if g_type == 1:
            cx = decode_float_or_dim(attrs.get("centerX")) or 0.0
            cy = decode_float_or_dim(attrs.get("centerY")) or 0.0
            r = decode_float_or_dim(attrs.get("gradientRadius")) or 10.0
            return f'<radialGradient id="{grad_id}" cx="{cx}" cy="{cy}" r="{r}" gradientUnits="userSpaceOnUse">{stops_str}</radialGradient>'
        else:
            x1 = decode_float_or_dim(attrs.get("startX")) or 0.0
            y1 = decode_float_or_dim(attrs.get("startY")) or 0.0
            x2 = decode_float_or_dim(attrs.get("endX")) or 0.0
            y2 = decode_float_or_dim(attrs.get("endY")) or 0.0
            return f'<linearGradient id="{grad_id}" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" gradientUnits="userSpaceOnUse">{stops_str}</linearGradient>'
    except Exception:
        return None

def vector_to_svg(root_elem, color_table=None, z_apk=None, drawable_id_to_file=None, res_name="res"):
    if not root_elem or root_elem["tag"] != "vector":
        return None

    # Check for empty / zero-path animated vectors
    paths = []
    def scan_paths(node):
        if node["tag"] == "path":
            pdata = node["attrs"].get("pathData", {}).get("str")
            if pdata and str(pdata).strip():
                paths.append(pdata)
        for c in node["children"]:
            scan_paths(c)
    scan_paths(root_elem)
    if not paths:
        return None

    safe_prefix = re.sub(r"[^a-zA-Z0-9_]", "_", res_name)
    attrs = root_elem["attrs"]
    vp_w = decode_float_or_dim(attrs.get("viewportWidth")) or 24.0
    vp_h = decode_float_or_dim(attrs.get("viewportHeight")) or 24.0
    width = decode_float_or_dim(attrs.get("width")) or vp_w
    height = decode_float_or_dim(attrs.get("height")) or vp_h
    clip_counter = [0]
    grad_counter = [0]
    defs = []
    def resolve_color_or_grad(attr_dict):
        if not attr_dict:
            return None
        if attr_dict["type"] == 0x01 and z_apk and drawable_id_to_file:
            ref_id = f"0x{attr_dict['data']:08x}"
            if ref_id in drawable_id_to_file:
                grad_counter[0] += 1
                gid = f"{safe_prefix}_vg_{grad_counter[0]}"
                grad_xml_path = drawable_id_to_file[ref_id]
                grad_def = resolve_gradient_element(z_apk, grad_xml_path, gid, color_table)
                if grad_def:
                    defs.append(grad_def)
                    return f"url(#{gid})"
        return decode_color(attr_dict, color_table)
    def render_node(node):
        tag = node["tag"]
        n_attrs = node["attrs"]
        if tag == "path":
            path_data = n_attrs.get("pathData", {}).get("str")
            if not path_data or not str(path_data).strip():
                return ""
            fill = resolve_color_or_grad(n_attrs.get("fillColor"))
            stroke = resolve_color_or_grad(n_attrs.get("strokeColor"))
            stroke_w = decode_float_or_dim(n_attrs.get("strokeWidth"))
            if not fill and not stroke:
                fill = "#000000"
            elif not fill:
                fill = "none"
            svg_attrs = [f'd="{path_data}"', f'fill="{fill}"']
            fill_alpha = decode_float_or_dim(n_attrs.get("fillAlpha"))
            if fill_alpha is not None and fill_alpha < 1.0:
                svg_attrs.append(f'fill-opacity="{fill_alpha:.3f}"')
            fill_type = n_attrs.get("fillType", {}).get("data", 0)
            if fill_type == 1:
                svg_attrs.append('fill-rule="evenodd"')
            if stroke and stroke != "none":
                svg_attrs.append(f'stroke="{stroke}"')
                if stroke_w:
                    svg_attrs.append(f'stroke-width="{stroke_w:.2f}"')
                stroke_alpha = decode_float_or_dim(n_attrs.get("strokeAlpha"))
                if stroke_alpha is not None and stroke_alpha < 1.0:
                    svg_attrs.append(f'stroke-opacity="{stroke_alpha:.3f}"')
                cap = n_attrs.get("strokeLineCap", {}).get("data")
                if cap == 0:
                    svg_attrs.append('stroke-linecap="butt"')
                elif cap == 1:
                    svg_attrs.append('stroke-linecap="round"')
                elif cap == 2:
                    svg_attrs.append('stroke-linecap="square"')
                join = n_attrs.get("strokeLineJoin", {}).get("data")
                if join == 0:
                    svg_attrs.append('stroke-linejoin="miter"')
                elif join == 1:
                    svg_attrs.append('stroke-linejoin="round"')
                elif join == 2:
                    svg_attrs.append('stroke-linejoin="bevel"')
            return f'<path {" ".join(svg_attrs)}/>'
        elif tag == "group":
            tx = decode_float_or_dim(n_attrs.get("translateX")) or 0.0
            ty = decode_float_or_dim(n_attrs.get("translateY")) or 0.0
            rot = decode_float_or_dim(n_attrs.get("rotation")) or 0.0
            px = decode_float_or_dim(n_attrs.get("pivotX")) or 0.0
            py = decode_float_or_dim(n_attrs.get("pivotY")) or 0.0
            sx = decode_float_or_dim(n_attrs.get("scaleX"))
            sy = decode_float_or_dim(n_attrs.get("scaleY"))
            sx = 1.0 if sx is None else sx
            sy = 1.0 if sy is None else sy
            transforms = []
            if tx != 0.0 or ty != 0.0:
                transforms.append(f"translate({tx} {ty})")
            if px != 0.0 or py != 0.0:
                transforms.append(f"translate({px} {py})")
            if rot != 0.0:
                transforms.append(f"rotate({rot})")
            if sx != 1.0 or sy != 1.0:
                transforms.append(f"scale({sx} {sy})")
            if px != 0.0 or py != 0.0:
                transforms.append(f"translate({-px} {-py})")
            inner = render_children(node["children"])
            if transforms:
                t_str = " ".join(transforms)
                return f'<g transform="{t_str}">{inner}</g>'
            else:
                return f'<g>{inner}</g>'
        else:
            return render_children(node["children"])
    def render_children(children):
        # Android clip-path affects subsequent siblings until the enclosing group ends.
        body, opened = [], 0
        for node in children:
            if node["tag"] == "clip-path":
                clip_counter[0] += 1
                cid = f"{safe_prefix}_clip_{clip_counter[0]}"
                path_data = node["attrs"].get("pathData", {}).get("str", "")
                rule = "evenodd" if node["attrs"].get("fillType", {}).get("data") == 1 else "nonzero"
                defs.append(f'<clipPath id="{cid}"><path d="{path_data}" clip-rule="{rule}"/></clipPath>')
                body.append(f'<g clip-path="url(#{cid})">')
                opened += 1
            else:
                body.append(render_node(node))
        return "".join(body) + "</g>" * opened
    body = render_children(root_elem["children"])
    defs_str = f'<defs>{"".join(defs)}</defs>' if defs else ""
    alpha = decode_float_or_dim(attrs.get("alpha"))
    alpha_attr = f' opacity="{alpha}"' if alpha is not None else ""
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vp_w} {vp_h}" width="{width}" height="{height}"{alpha_attr}>{defs_str}{body}</svg>'

def build_color_table(res_file):
    colors = {}
    with open(res_file, "r", encoding="utf-8", errors="ignore") as f:
        in_color = False
        current_id = None
        current_name = None
        for line in f:
            if "type color" in line:
                in_color = True
                continue
            elif line.startswith("  type "):
                in_color = False
                continue
            if in_color:
                m_col = re.match(r"^\s+resource\s+(0x[0-9a-fA-F]+)\s+color/(\S+)", line)
                if m_col:
                    current_id = m_col.group(1).lower()
                    current_name = m_col.group(2)
                    continue
                if current_id:
                    line_str = line.strip()
                    m_hex = re.search(r"#([0-9a-fA-F]{8}|[0-9a-fA-F]{6})", line_str)
                    if m_hex:
                        hex_str = m_hex.group(0).lower()
                        colors[current_id] = hex_str
                        colors[current_name] = hex_str
                        current_id = None
                    else:
                        m_ref = re.search(r"@(?:0x([0-9a-fA-F]+)|color/(\S+))", line_str)
                        if m_ref:
                            ref_target = f"0x{m_ref.group(1).lower()}" if m_ref.group(1) else m_ref.group(2)
                            colors[current_id] = ("REF", ref_target)
                            colors[current_name] = ("REF", ref_target)
                            current_id = None
    resolved = {
        "0x0106000b": "#ffffff",
        "0x0106000c": "#000000",
        "0x0106000d": "none",
        "0x0106000e": "#444444",
        "0x0106000f": "#888888",
        "0x01060010": "#cccccc"
    }
    for k, v in colors.items():
        if isinstance(v, str):
            resolved[k] = v
    for _ in range(5):
        for k, v in colors.items():
            if isinstance(v, tuple) and v[0] == "REF":
                target = v[1]
                if target in resolved:
                    resolved[k] = resolved[target]
    return resolved

def parse_resources_txt(path):
    drawables = {}
    with open(path, "r", encoding="utf-8", errors="ignore") as f:
        in_section = False
        current_res = None
        for line in f:
            if "type drawable" in line:
                in_section = True
                current_res = None
                continue
            elif line.startswith("  type "):
                in_section = False
                current_res = None
                continue
            if in_section:
                m_res = re.match(r"^\s+resource\s+(0x[0-9a-fA-F]+)\s+drawable/(\S+)", line)
                if m_res:
                    res_id = m_res.group(1).lower()
                    res_name = m_res.group(2)
                    current_res = {"id": res_id, "name": res_name, "configs": []}
                    drawables[res_name] = current_res
                    continue
                if current_res:
                    line_str = line.strip()
                    if line_str.startswith("(") and ")" in line_str:
                        qual = line_str[1:line_str.index(")")]
                        rest = line_str[line_str.index(")") + 1:].strip()
                        m_file = re.match(r"^(?:\(file\)\s+)?(\S+?)(?:\s+type=(\S+))?$", rest)
                        if m_file:
                            current_res["configs"].append({
                                "qual": qual,
                                "file": m_file.group(1),
                                "type": m_file.group(2) or "",
                                "raw": rest
                            })
                        else:
                            current_res["configs"].append({"qual": qual, "raw": rest})
    return drawables

def assign_curated_tags(name):
    if name.startswith("$") or "background" in name or "cab_" in name:
        return []
    nl = name.lower()
    tags = []
    if any(k in nl for k in ["e2ee", "setting_ic_security", "safety_check", "passcode_img", "backup_history_protect", "ic_card_lock", "adx_ic_passkey"]) or (("lock" in nl) and not any(b in nl for b in ["block", "clock", "flock"])):
        tags.append("lock")
    if any(k in nl for k in ["mark_read", "system_unread", "badge_thread"]) or any(e in nl for e in ["beauty_eye_normal", "beauty_eye_selected", "slider_beauty_eye"]):
        tags.append("read")
    if any(k in nl for k in ["unsend", "user_recall", "edit_trash", "trash_vector", "delete_normal", "delete_button_new_design", "undo_normal"]):
        tags.append("unsend")
    if any(k in nl for k in ["menu_overflow", "header_plusmenu", "menu_copy", "menu_cut", "menu_paste", "menu_selectall", "menu_share", "ic_list_line_ai", "navi_menu"]):
        tags.append("menu")
    if any(k in nl for k in ["chatlist_badge", "badge_thread", "badge_openchat", "badge_square"]) or ("badge" in nl and any(x in nl for x in ["icon", "tab", "chat"])):
        tags.append("badge")
    if any(k in nl for k in ["abc_ic_ab_back", "arrow_drop", "header_back", "chevron_down", "chevron_right", "navi_back"]):
        tags.append("chevron")
    return tags

def main():
    script_dir = os.path.dirname(os.path.abspath(__file__))
    default_tmpl = os.path.join(script_dir, "icon_catalog_template.html")
    parser = argparse.ArgumentParser(description="Build LINE Native Icon Catalog")
    parser.add_argument("--apk17", default="work/samples/line-26.17.0/base.apk")
    parser.add_argument("--apk7", default="work/samples/line-26.7.0/base.apk")
    parser.add_argument("--res17", default="work/analysis/resources.txt")
    parser.add_argument("--res7", default="work/samples/line-26.7.0/resources.txt")
    parser.add_argument("--docs-dir", default="docs/icons")
    parser.add_argument("--dist-dir", default="dist")
    parser.add_argument("--work-dir", default="work/icon-catalog")
    parser.add_argument("--template", default=default_tmpl)
    args = parser.parse_args()

    t_start = time.time()
    os.makedirs(args.docs_dir, exist_ok=True)
    os.makedirs(args.dist_dir, exist_ok=True)
    os.makedirs(args.work_dir, exist_ok=True)

    print(f"[1/6] Parsing resource dumps...")
    d17 = parse_resources_txt(args.res17)
    d7 = parse_resources_txt(args.res7)
    all_names = sorted(list(set(d17.keys()) | set(d7.keys())))
    print(f"      26.17.0 drawables: {len(d17)}")
    print(f"      26.7.0 drawables:  {len(d7)}")
    print(f"      Total unique drawables: {len(all_names)}")

    print(f"[2/6] Building color resolution tables...")
    c17 = build_color_table(args.res17)
    c7 = build_color_table(args.res7)

    print(f"[3/6] Opening APK archives...")
    z17 = zipfile.ZipFile(args.apk17, "r")
    z7 = zipfile.ZipFile(args.apk7, "r")
    z17_names = set(z17.namelist())
    z7_names = set(z7.namelist())

    drawable_id_to_file17 = {}
    for n, r in d17.items():
        for c in r["configs"]:
            if c.get("file"):
                drawable_id_to_file17[r["id"]] = c["file"]
                break
    drawable_id_to_file7 = {}
    for n, r in d7.items():
        for c in r["configs"]:
            if c.get("file"):
                drawable_id_to_file7[r["id"]] = c["file"]
                break

    catalog = []
    counts = {
        "total": len(all_names),
        "both": 0,
        "only_17": 0,
        "only_7": 0,
        "vector": 0,
        "raster": 0,
        "non_standalone": 0,
        "color_ref": 0
    }
    reasons_breakdown = Counter()
    density_rank = {"xxxhdpi": 6, "xxhdpi": 5, "xhdpi": 4, "hdpi": 3, "mdpi": 2, "ldpi": 1}

    print(f"[4/6] Processing {len(all_names)} drawables...")
    for idx, name in enumerate(all_names):
        v17 = d17.get(name)
        v7 = d7.get(name)
        if v17 and v7:
            ver_avail = "both"
            counts["both"] += 1
        elif v17:
            ver_avail = "26.17.0"
            counts["only_17"] += 1
        else:
            ver_avail = "26.7.0"
            counts["only_7"] += 1
        id17 = v17["id"] if v17 else None
        id7 = v7["id"] if v7 else None
        configs17 = v17["configs"] if v17 else []
        configs7 = v7["configs"] if v7 else []
        all_cfgs = [(c, z17, c17, drawable_id_to_file17) for c in configs17 if c.get("file") and c["file"] in z17_names]
        if not all_cfgs:
            all_cfgs = [(c, z7, c7, drawable_id_to_file7) for c in configs7 if c.get("file") and c["file"] in z7_names]
        item = {
            "name": name,
            "versions": ver_avail,
            "id17": id17,
            "id7": id7,
            "type": None,
            "sub_type": None,
            "reason": None,
            "curated": assign_curated_tags(name),
            "file": None,
            "preview_type": None,
            "preview": None
        }
        if not all_cfgs:
            item["type"] = "color"
            item["sub_type"] = "color_reference"
            item["reason"] = "直接純色或資源參照 (Direct color or resource reference, non-standalone)"
            counts["color_ref"] += 1
            reasons_breakdown["color_reference"] += 1
            catalog.append(item)
            continue
        def cfg_priority(entry):
            cfg = entry[0]
            f = cfg["file"].lower()
            if f.endswith(".xml"):
                return 100
            qual = cfg.get("qual", "").lower()
            for k, rank in density_rank.items():
                if k in qual or k in f:
                    return rank
            return 0
        all_cfgs.sort(key=cfg_priority, reverse=True)
        best_cfg, best_z, best_colors, best_grad_map = all_cfgs[0]
        file_path = best_cfg["file"]
        item["file"] = file_path
        base, ext = os.path.splitext(file_path)
        ext = ext.lower()
        if base.endswith(".9"):
            ext = ".9.png"
        if ext == ".xml":
            xml_data = best_z.read(file_path)
            tree = parse_axml_tree(xml_data)
            root_tag = tree["tag"] if tree else "unknown"
            if root_tag == "vector":
                svg_str = vector_to_svg(tree, best_colors, best_z, best_grad_map, res_name=name)
                if svg_str:
                    item["type"] = "vector"
                    item["sub_type"] = "vector"
                    item["preview_type"] = "svg"
                    b64_svg = base64.b64encode(svg_str.encode("utf-8")).decode("ascii")
                    item["preview"] = f"data:image/svg+xml;base64,{b64_svg}"
                    item["svg"] = svg_str
                    counts["vector"] += 1
                else:
                    item["type"] = "non_standalone"
                    item["sub_type"] = "animated_zero_path"
                    item["reason"] = "空白或零長度向量路徑 (Zero-length/empty vector path; designed for runtime ObjectAnimator)"
                    counts["non_standalone"] += 1
                    reasons_breakdown["animated_zero_path"] += 1
            else:
                item["type"] = "non_standalone"
                item["sub_type"] = root_tag
                reason_map = {
                    "gradient": "AAPT2 拆分向量漸層 (Vector Split Gradient Resource，由上層向量 XML 參照，非獨立圖標)",
                    "shape": "XML 漸層/圖形定義 (GradientDrawable/Shape，非獨立可繪項目)",
                    "selector": "狀態選取器 (StateListDrawable，依點擊/選取等狀態動態呈現，非獨立圖標)",
                    "layer-list": "多層組合可繪資源 (LayerDrawable，複合圖層結構)",
                    "objectAnimator": "物件動畫屬性 XML (Property Animator)",
                    "animated-vector": "向量動畫資源 (AnimatedVectorDrawable，需搭配 Animator 觸發)",
                    "animated-selector": "狀態動畫選取器 (AnimatedStateListDrawable)",
                    "inset": "邊距嵌入容器 (InsetDrawable)",
                    "rotate": "旋轉容器 (RotateDrawable)",
                    "ripple": "觸碰漣漪效果 (RippleDrawable)",
                    "nine-patch": "九宮格容器 XML (NinePatch XML)",
                    "animation-list": "幀動畫清單 (AnimationDrawable)",
                    "transition": "過渡動畫資源 (TransitionDrawable)",
                    "bitmap": "點陣圖 XML 參照容器 (Bitmap XML Wrapper)",
                    "set": "動畫集合 (Animation Set)",
                    "clip": "裁切可繪容器 (ClipDrawable)",
                    "color": "純色可繪資源 (ColorDrawable)"
                }
                item["reason"] = reason_map.get(root_tag, f"複合 XML 結構 ({root_tag})，非獨立展示圖標")
                counts["non_standalone"] += 1
                reasons_breakdown[root_tag] += 1
        elif ext in [".webp", ".png", ".jpg", ".jpeg", ".9.png"]:
            img_data = best_z.read(file_path)
            mime = "image/png" if ext.endswith("png") else ("image/jpeg" if "jp" in ext else "image/webp")
            b64 = base64.b64encode(img_data).decode("ascii")
            item["type"] = "raster"
            item["sub_type"] = ext.lstrip(".")
            item["preview_type"] = "image"
            item["preview"] = f"data:{mime};base64,{b64}"
            counts["raster"] += 1
        else:
            item["type"] = "non_standalone"
            item["sub_type"] = ext.lstrip(".")
            item["reason"] = f"未支援之檔案格式 ({ext})"
            counts["non_standalone"] += 1
            reasons_breakdown[f"ext_{ext}"] += 1
        catalog.append(item)

    print(f"\n[5/6] Verification Summary:")
    print(f"      Total unique drawables: {counts['total']}")
    print(f"      - In both versions:     {counts['both']}")
    print(f"      - In 26.17.0 only:      {counts['only_17']}")
    print(f"      - In 26.7.0 only:       {counts['only_7']}")
    print(f"      Previewable Standalone: {counts['vector'] + counts['raster']}")
    print(f"      - Standalone Vector (SVG): {counts['vector']}")
    print(f"      - Standalone Raster:       {counts['raster']}")
    print(f"      Non-standalone entries: {counts['non_standalone'] + counts['color_ref']}")
    print(f"      - Complex XML drawables:   {counts['non_standalone']}")
    print(f"      - Direct Color/References: {counts['color_ref']}")

    summary_report = {
        "generated_at": time.strftime("%Y-%m-%d %H:%M:%S UTC", time.gmtime()),
        "counts": counts,
        "non_standalone_reasons": dict(reasons_breakdown.most_common())
    }
    with open(os.path.join(args.work_dir, "catalog_summary.json"), "w", encoding="utf-8") as f:
        json.dump(summary_report, f, ensure_ascii=False, indent=2)
    docs_summary_path = os.path.join(args.docs_dir, "summary.json")
    with open(docs_summary_path, "w", encoding="utf-8") as f:
        json.dump(summary_report, f, ensure_ascii=False, indent=2)
    print(f"      Saved {docs_summary_path}")

    catalog_json_path = os.path.join(args.docs_dir, "catalog.json")
    print(f"[6/6] Generating self-contained browsable artifacts...")
    with open(catalog_json_path, "w", encoding="utf-8") as f:
        json.dump(catalog, f, ensure_ascii=False)
    json_size_mb = os.path.getsize(catalog_json_path) / (1024 * 1024)
    print(f"      Saved {catalog_json_path} ({json_size_mb:.2f} MB)")

    with open(args.template, "r", encoding="utf-8") as tf:
        tmpl = tf.read()
    previewable_count = counts["vector"] + counts["raster"]
    html_out = tmpl.replace("__TOTAL__", str(counts["total"])) \
                   .replace("__BOTH__", str(counts["both"])) \
                   .replace("__ONLY17__", str(counts["only_17"])) \
                   .replace("__ONLY7__", str(counts["only_7"])) \
                   .replace("__PREVIEWABLE__", str(previewable_count)) \
                   .replace("__VECTOR__", str(counts["vector"])) \
                   .replace("__RASTER__", str(counts["raster"])) \
                   .replace("__NON_STANDALONE__", str(counts["non_standalone"])) \
                   .replace("__COLOR_REF__", str(counts["color_ref"])) \
                   .replace("__CATALOG_JSON__", json.dumps(catalog, ensure_ascii=False))

    html_path = os.path.join(args.docs_dir, "index.html")
    with open(html_path, "w", encoding="utf-8") as f:
        f.write(html_out)
    html_size_mb = os.path.getsize(html_path) / (1024 * 1024)
    print(f"      Saved {html_path} ({html_size_mb:.2f} MB)")

    zip_dist_path = os.path.join(args.dist_dir, "LINE-icon-catalog-20261106.zip")
    with zipfile.ZipFile(zip_dist_path, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.write(html_path, arcname="index.html")
        zf.write(catalog_json_path, arcname="catalog.json")
        zf.write(docs_summary_path, arcname="summary.json")
    zip_size_mb = os.path.getsize(zip_dist_path) / (1024 * 1024)
    print(f"      Saved {zip_dist_path} ({zip_size_mb:.2f} MB)")
    print(f"\nAll icon catalog artifacts successfully built in {time.time() - t_start:.2f}s!")

if __name__ == "__main__":
    main()
