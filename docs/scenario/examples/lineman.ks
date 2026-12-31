# 七号站的回铃
# config/fhscenario/npc/lineman.ks  ·  任务入口 npc/lineman#dispatch
# 七号站任务把本次右键命中的石按钮用作电键。桌旁和入口都从现场求出。

@label name=dispatch
@hudDialog show=1
报务员「按约定，南谷听见咱们叫号，该回两声。刚才那一下……怕是电键回弹。」[l]
@er

# 在演员出场前做决定。读档回到任一分支都能从头布置现场。
@save name=decide
@hudDialog show=1
@choice id=fh7_check text1="再叫一次，这回只敲一下" l1=send text2="把电键空出来，等南谷回话" l2=listen

@label name=send
@hudDialog show=1
@er
@npcBegin site=current skip=report fail=report
@npcPoint id=key from=trigger
@npcPoint id=ring block=minecraft:bell near=key fallback=key
@npcPoint id=work slot=operate near=key
@npcPoint id=desk slot=visitor near=key
@npcPoint id=entry slot=entrance near=desk fallback=desk
@npcCast id=op skin=efe spawn=work face=key
@npcCast id=lin skin=kai spawn=entry face=op hand=minecraft:lantern

# 两条轨同时起算。巡线员实际走到桌边后才转向报务员。
@npcBlock
@npcTrack who=lin
@npcMove to=desk speed=2 max=80
@npcLook target=op t=6
@npcTrack who=op at=6
@npcLook target=lin t=8
@npcPlay wait=0
巡线员「我盯着你的手。你松开以后，咱们再开始数。」[l]
@npcWait
@er

# 报务员看向电键、伸手、触键发声、收手、回头。巡线员同时盯住电键。
@npcBlock
@npcTrack who=op
@npcLook target=key t=6
@npcPose pose=press target=key t=12
@npcSound n=minecraft:block.stone_button.click_on source=key
@npcPose pose=idle t=6
@npcLook target=lin t=6
@npcTrack who=lin at=2
@npcLook target=key t=6
@npcPlay

# 同一块里的独立动作共用起点。两声之间不插翻页。
@npcBlock
@npcSound n=minecraft:block.bell.use source=ring at=10
@npcLook who=lin target=ring at=12 t=6
@npcSound n=minecraft:block.bell.use source=ring at=20
@npcLook who=op target=ring at=22 t=8
@npcPose who=lin pose=raise target=ring at=24 t=12
@npcPlay min=40

# 放下灯和转头同时开始，报务员晚 4 刻回头。
@npcBlock
@npcPose who=lin pose=idle t=10
@npcLook who=lin target=op t=8
@npcLook who=op target=lin at=4 t=8
@npcPlay wait=0
巡线员「你手都收回去了，它才响的。两声，一声没少。」[l]
@npcWait
@jump l=report

@label name=listen
@hudDialog show=1
@er
@npcBegin site=current skip=report fail=report
@npcPoint id=key from=trigger
@npcPoint id=ring block=minecraft:bell near=key fallback=key
@npcPoint id=desk slot=visitor near=key
@npcCast id=lin skin=kai spawn=desk face=key hand=minecraft:lantern

# 操作位留空。举灯指向电键，等玩家看清，再留一秒静默。
@npcBlock
@npcPose who=lin pose=raise target=key t=12
@npcPlay wait=0
巡线员「我把灯举高点。看，谁也没碰它。」[l]
@npcWait
@er

@npcBlock
@npcSound n=minecraft:block.bell.use source=ring at=20
@npcLook who=lin target=ring at=22 t=6
@npcSound n=minecraft:block.bell.use source=ring at=30
@npcPose who=lin pose=idle at=34 t=10
@npcPlay min=48
巡线员「两声！你也看见了吧，咱们这头的电键动都没动。」[l]

# 两条分支、主动跳过和场地失效都到这里。记录单独成页，读档也能看懂。
@label name=report
@npcEnd fade=6
@hudDialog show=1
@er
七号站值班簿　南谷回铃两声，确认有人值守。请带上提灯，沿电线向南谷出发。[l]
@er
@hudDialog show=0
@end
