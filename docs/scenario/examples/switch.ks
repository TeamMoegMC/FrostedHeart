# 动作分轨演示。任务需绑定实际点击的磨制黑石按钮。
@npcBegin site=current skip=out fail=out
@npcPoint id=key from=trigger
@npcPoint id=work slot=operate near=key
@npcCast id=op skin=efe spawn=work face=key
@npcBlock
@npcTrack who=op
@npcAction id=twr:cold/shiver repeat=2
@npcLook target=key t=6
@npcAction id=twr:work/tap target=key
@npcAction id=twr:gesture/nod t=16
@npcPlay
@label name=out
@npcEnd fade=6
@end
