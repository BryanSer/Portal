package app.samedream.nana.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.samedream.nana.ui.platform.WebHtmlBlock
import app.samedream.nana.ui.theme.NanaButtonStyles
import app.samedream.nana.ui.theme.NanaColors

@Composable
fun RulesDialog(onDismiss: () -> Unit) {
    val rulesHtml = remember {
        """
        <div style="height:100%;overflow-y:auto;-webkit-overflow-scrolling:touch;padding-right:4px;font-size:13px;line-height:1.68;color:#6B594B;">
          <div style="margin-bottom:12px;">
            <div style="font-size:14px;font-weight:800;color:#2F241D;margin-bottom:4px;">1. 牌组与发牌（支持 2–6 人）</div>
            <div>数字 <strong>1～12</strong> 每种各 3 张（共 36 张；2 人局移除 11 和 12，共 30 张）。每人手牌自动按「从小到大」排好，其余暗扣在桌面中央。</div>
          </div>

          <div style="margin-bottom:12px;">
            <div style="font-size:14px;font-weight:800;color:#2F241D;margin-bottom:4px;">2. 轮到你时如何翻牌？（每回合翻满 3 张）</div>
            <div>每回合必须完成 <strong>3 次翻牌操作</strong>，目标是翻出 3 张相同数字凑成「三连」。每次翻牌可二选一：</div>
            <ul style="margin:6px 0 0 18px;padding:0;">
              <li>翻开桌面中央任意一张暗牌；</li>
              <li>指定任意一名玩家（包括你自己！），翻开他当前手牌中的「最小牌」或「最大牌」；</li>
              <li>同一回合可多次指定同一名玩家（会自动亮出他剩下手牌中的新最小/最大牌）；</li>
              <li>即使前两张数字不同，仍需完成第 3 次翻牌（非常适合用于探牌记位）；</li>
              <li>3 张翻完后：若全相同则收下三连，否则待全体在线玩家点击「我已看清」确认后再盖回原位、进入下一回合！</li>
            </ul>
          </div>

          <div style="margin-bottom:12px;background:#FFF5D4;border:1.5px solid #DDA11E;border-radius:12px;padding:10px 12px;">
            <div style="font-size:13.5px;font-weight:800;color:#B37000;margin-bottom:8px;">3. 三种获胜条件（经典七巧模式）</div>
            <div style="margin-bottom:6px;display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <span style="display:inline-block;padding:2px 7px;border-radius:7px;background:#FFF7D9;border:1.5px solid #C9860D;color:#B37000;font-weight:800;font-size:12px;">7×3</span>
              <span style="color:#2F241D;">集齐三张 7 → 立刻绝杀获胜！🏆</span>
            </div>
            <div style="margin-bottom:6px;display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <span style="display:inline-block;padding:2px 7px;border-radius:7px;background:#FFF5F2;border:1.5px solid #C94A38;color:#C94A38;font-weight:800;font-size:12px;">2×3</span>
              <strong style="color:#C9860D;">+</strong>
              <span style="display:inline-block;padding:2px 7px;border-radius:7px;background:#F8F4FE;border:1.5px solid #7A4EB5;color:#7A4EB5;font-weight:800;font-size:12px;">5×3</span>
              <span style="color:#2F241D;">= 7（或 11 - 4 = 7）→ 两组和/差为 7 的三连即胜！</span>
            </div>
            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <span style="display:inline-block;padding:2px 7px;border-radius:7px;background:#FFF4F6;border:1.2px solid #D95B6B;color:#D95B6B;font-weight:800;font-size:12px;">1×3</span>
              <span style="display:inline-block;padding:2px 7px;border-radius:7px;background:#F2F8FE;border:1.2px solid #2C75B8;color:#2C75B8;font-weight:800;font-size:12px;">4×3</span>
              <span style="display:inline-block;padding:2px 7px;border-radius:7px;background:#FFF5F0;border:1.2px solid #D65E2B;color:#D65E2B;font-weight:800;font-size:12px;">9×3</span>
              <span style="color:#2F241D;">任意 3 组三连即胜（火辣模式除外）</span>
            </div>
          </div>

          <div style="margin-bottom:10px;">
            <div style="font-size:14px;font-weight:800;color:#2F241D;margin-bottom:4px;">4. 三种模式区别</div>
            <div>• <strong>经典七巧 (Nana 原版)</strong>：三张 7 / 两组和差为 7 / 任意 3 组三连，满足其一即胜。</div>
            <div>• <strong>轻松三连 (Simple)</strong>：三张 7 或任意 3 组三连即胜。</div>
            <div>• <strong>火辣七巧 (Spicy)</strong>：只能靠三张 7 或两组和差为 7 获胜，普通 3 组不算赢！</div>
          </div>

          <div style="font-size:11.5px;color:#978475;border-top:1px solid #E5D9C5;padding-top:8px;">
            玩法致敬日本经典实体桌游《Nana / Trio》（设计师：<strong>宮野華也</strong> Kaya Miyano），支持原版 2–6 人联机与外部 AI Agent 参战。
          </div>
        </div>
        """.trimIndent()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp),
            shape = RoundedCornerShape(18.dp),
            color = NanaColors.PaperSurface,
            border = BorderStroke(2.dp, NanaColors.BorderStrong),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Nana（七巧记忆）玩法指南",
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NanaColors.InkDark,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) {
                        Text("关闭", color = NanaColors.Terracotta, fontWeight = FontWeight.Bold)
                    }
                }

                WebHtmlBlock(
                    html = rulesHtml,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).height(420.dp),
                )

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = NanaButtonStyles.primary(NanaColors.SageGreen),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("明白了，开始打牌！", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
