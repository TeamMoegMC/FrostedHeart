# 双人交接。由点击方块的任务触发，不能直接 jump 代替点击。
@label name=handover
@npcBegin site=current skip=out fail=out
@npcPoint id=key from=trigger
@npcPoint id=desk slot=visitor near=key
@npcPoint id=mate slot=partner near=desk
@npcCast id=lin skin=kai spawn=desk face=key hand=minecraft:lantern
@npcCast id=op skin=efe spawn=mate face=lin
@npcBlock
@npcLook who=lin target=op t=8
@npcLook who=op target=lin t=8
@npcPlay
@npcBlock
@npcAction id=twr:social/hand_over who=lin other=op
@npcPlay
@npcBlock
@npcAction id=twr:gesture/nod who=op
@npcAction id=twr:gesture/wave who=lin at=4
@npcPlay
@label name=out
@npcEnd fade=6
@end
