#!/usr/bin/env bash
# 第二版 UI 全页面自动化测试（模拟器）
export MSYS_NO_PATHCONV=1
E=emulator-5554
PKG=com.example.cardmanager
mkdir -p /tmp/uitest
shot(){ adb -s $E exec-out screencap -p > /tmp/uitest/$1.png; }
dump(){ adb -s $E shell "uiautomator dump /data/local/tmp/ui.xml" >/dev/null 2>&1; adb -s $E exec-out cat /data/local/tmp/ui.xml > /tmp/uitest/$1.xml; }
texts(){ tr '>' '>\n' < /tmp/uitest/$1.xml | grep -oE 'text="[^"]{1,40}"' | sed 's/text=//'; }
PASS=0; FAIL=0
check(){ if [ "$1" = "ok" ]; then echo "  PASS: $2"; PASS=$((PASS+1)); else echo "  FAIL: $2"; FAIL=$((FAIL+1)); fi; }

echo "=== 1. 工作台（首页） ==="
adb -s $E shell input tap 108 2240; sleep 1.5; shot home; dump home
texts home | grep -q "工作台" && check ok "标题=工作台" || check no "标题"
texts home | grep -q "在库" && texts home | grep -q "待确认" && texts home | grep -q "累计发货" && check ok "统计三卡" || check no "统计三卡"
texts home | grep -q "取出并复制" && check ok "hero 卡主按钮" || check no "hero 主按钮"
texts home | grep -q "指定卡密" && check ok "链接行" || check no "链接行"

echo "=== 2. 库存页 ==="
adb -s $E shell input tap 324 2240; sleep 1.5; shot inv; dump inv
texts inv | grep -q "库存" && check ok "标题=库存" || check no "标题"
texts inv | grep -q "搜索当前类型卡密" && check ok "搜索框常驻" || check no "搜索框"
texts inv | grep -q "切换类型" && check ok "类型切换" || check no "类型切换"
tr '>' '>\n' < /tmp/uitest/inv.xml | grep -q 'resource-id="com.example.cardmanager:id/statusDot"' && check ok "状态圆点存在" || check no "状态圆点"

echo "=== 3. 快捷页 ==="
adb -s $E shell input tap 540 2240; sleep 1.5; shot quick; dump quick
texts quick | grep -q "快捷内容" && check ok "标题=快捷内容" || check no "标题"
N=$(tr '>' '>\n' < /tmp/uitest/quick.xml | grep -c 'resource-id="com.example.cardmanager:id/thumbnail"')
[ "$N" -ge 1 ] 2>/dev/null && check ok "左文右图缩略图 x$N" || check no "缩略图（示例数据未seed?）"
texts quick | grep -q "点击复制" && check ok "点击复制提示" || check no "点击复制提示"

echo "=== 4. 模板页 ==="
adb -s $E shell input tap 756 2240; sleep 1.5; shot tmpl; dump tmpl
T=$(adb -s $E shell "dumpsys activity top | grep -c 'TemplateFragment'" | tr -d '\r')
[ "$T" -ge 1 ] && check ok "TemplateFragment 已挂载" || check no "TemplateFragment"

echo "=== 5. 我的页 ==="
adb -s $E shell input tap 972 2240; sleep 1.5; shot me; dump me
texts me | grep -q "累计发货" && check ok "统计主色卡" || check no "统计卡"
texts me | grep -q "发货记录" && texts me | grep -q "类型管理" && texts me | grep -q "备份与恢复" && check ok "数据组" || check no "数据组"
texts me | grep -q "外观" && texts me | grep -q "关于" && check ok "偏好组" || check no "偏好组"

echo "=== 6. 发货记录二级页 ==="
adb -s $E shell input tap 972 2200; sleep 1.5
# 点击「发货记录」行（在统计卡下方列表第一项）
R=$(tr '>' '>\n' < /tmp/uitest/me.xml | grep -oE 'text="发货记录"[^>]*bounds="\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+,[0-9]+' | head -1)
if [ -n "$R" ]; then
  X=$(echo $R | cut -d, -f1); Y=$(echo $R | cut -d, -f2)
  adb -s $E shell input tap $((X+80)) $((Y+40)); sleep 1.5; shot hist; dump hist
  texts hist | grep -q "发货记录" && check ok "二级页打开" || check no "二级页"
  adb -s $E shell input keyevent 4; sleep 1.5; shot back_me; dump back_me
  texts back_me | grep -q "外观" && check ok "返回键回我的页" || check no "返回"
else
  check no "定位发货记录行"
fi

echo "=== 7. 外观切换深色 ==="
adb -s $E shell input tap 108 2240; sleep 1.5
M=$(tr '>' '>\n' < /tmp/uitest/back_me.xml | grep -oE 'content-desc="更多"[^>]*bounds="\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+,[0-9]+' | head -1)
adb -s $E shell input tap 1010 200; sleep 1; shot menu; dump menu
if texts menu | grep -q "外观"; then
  check ok "菜单含外观"
  R=$(tr '>' '>\n' < /tmp/uitest/menu.xml | grep -oE 'text="外观"[^>]*bounds="\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+,[0-9]+' | head -1)
  X=$(echo $R | cut -d, -f1); Y=$(echo $R | cut -d, -f2)
  adb -s $E shell input tap $((X+80)) $((Y+20)); sleep 1; shot appear; dump appear
  R=$(tr '>' '>\n' < /tmp/uitest/appear.xml | grep -oE 'text="深色"[^>]*bounds="\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+,[0-9]+' | head -1)
  X=$(echo $R | cut -d, -f1); Y=$(echo $R | cut -d, -f2)
  adb -s $E shell input tap $((X+80)) $((Y+20)); sleep 2; shot dark; dump dark
  texts dark | grep -q "工作台" && check ok "深色模式生效(返回)" || check no "深色切换"
else
  check no "菜单无外观项"
fi

echo ""
echo "===== 结果: PASS=$PASS FAIL=$FAIL ====="
