*call
@fullScreenDialog show=1 y=0.66
耳机里有两个人在同时呼救。电池只能撑到下一次发报。[l]
@er
@save name=route_vote
@fullScreenDialog show=1 y=0.66
先联系哪座营地？[r]
[link l=north]北坡，那里还有一队矿工。[endlink][r]
[link l=south]南谷，去接上巡线员。[endlink]
@wc id=route

@label name=north
@fullScreenDialog show=1 y=0.66
你们把频率调到了北坡。听筒里传来矿镐敲击铁轨的声音。[l]
@objectiveHint text="北坡已收到呼叫，等待矿工回电。"
@jump l=send

@label name=south
@fullScreenDialog show=1 y=0.66
你们接通了南谷。一个沙哑的声音在反复念着同一个坐标。[l]
@objectiveHint text="南谷已收到呼叫，等待巡线员回电。"

@label name=send
@er
@fullScreenDialog show=0
@critical id=dispatch_receipt
@giveItem i=minecraft:paper c=1
@endcritical
@end

*answer
@fullScreenDialog show=1 y=0.66
“收到。我们看见你们的信号灯了！”[l]
@er
@fullScreenDialog show=0
@objectiveHint text="救援队已经出发。"
@end

*relieved
@critical id=relief_receipt
@giveItem i=minecraft:paper c=1
@endcritical
@fullScreenDialog show=1 y=0.66
“这里是总台。两座营地都报了平安，你们可以交班了。”[l]
@er
@fullScreenDialog show=0
@objectiveHint text="总台已接手联络。"
@end
