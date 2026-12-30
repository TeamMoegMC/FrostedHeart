*bell
@eval exp="rangBell = 1"
@hudDialog show=1
钟绳硬得像根木棍。你拽了两下，第三下才把钟撞响。[r]
棚顶的雪轰然落下。底下有人喊了一声，尾音全埋在回声里。[r]
你把手搭在绳上，等站台静下来。[l]
@er
@hudDialog show=0
@objectiveHint text="等 9 秒让回声散去，再右键方块敲钟。提前敲不算。"
@end

*search
@eval exp="rangBell = 0"
@hudDialog show=1
你贴着铁轨走。每响一下，靴底就跟着轻轻一颤。[r]
一截红毛线从雪里探出来，扯一扯，底下竟有人往回拽。[r]
顺着毛线摸过去，你碰到了一道铁缝。[l]
@er
@hudDialog show=0
@objectiveHint text="沿铁缝离开新起点超过 6 格，再右键方块一次。两项顺序不限。"
@end

*found
@hudDialog show=1
@if exp="rangBell == 1"
第二声钟响过，脚边一块木板翘了起来。[r]
“听见了，听见了！帮我抬一下，别再敲啦。”[r]
你掀起检修盖，一个满头冰碴的老人伸出手来。[l]
@objectiveHint text="扳道工听见了钟声。你从站台下拉出了他。"
@else
你用肩膀顶开检修盖。一只缠着红毛线的手从里面伸出来。[r]
“这线是我孙女缝在袖口的。她总说我出门就丢手套。”[r]
老人借你的力爬上来，低头看了看自己光着的右手。[l]
@objectiveHint text="多亏那截红毛线，你找到了被困的扳道工。"
@endif
@er
@save name=found_switch
@hudDialog show=1
“手套还在道岔上。刚才我钻下去修加热器，盖子就叫雪封了。”[r]
他指向远处两点昏黄的灯光。“那趟车上还有人等着回家。”[l]
@er
@hudDialog show=0
@flag name=birchline_found
@end

*whistle
@hudDialog show=1
汽笛短短地响了一声。老人把耳朵贴到冰凉的铁杆上。[r]
“司机在问，还要等多久。”[r]
他屈起指节敲了两短一长。“我跟他说，咱们还在这儿。”[l]
@er
@hudDialog show=0
@objectiveHint text="预热共需 12 秒。同时从右键、离开起点超过 10 格、等待 30 秒中任选两项。"
@end

*thawed
@hudDialog show=1
冰壳沿着铁杆裂开。那只冻硬的手套掉了下来，五根指头还攥着。[r]
老人小心掰开它，露出半截磨得发亮的铜销。[r]
“找着了！往后站，等它落到底。”[l]
@er
@hudDialog show=0
@objectiveHint text="等锁销下落 6 秒。届时右键方块，或让自己距新起点超过 8 格。"
@end

*locked
@hudDialog show=1
咔哒。两道铁轨终于合拢，红灯熄了。[r]
车轮碾过接缝。第一扇亮着灯的车窗里，一个孩子正拿袖口擦玻璃。[r]
老人举起那只湿淋淋的手套。孩子也举起手，袖口垂着一截红毛线。[l]
@er
@hudDialog show=0
@objectiveHint text="进站信号转绿。末班车在白桦站停了下来。"
@flag name=birchline_locked
@end

*stay
@eval exp="onBoard = 0"
@hudDialog show=1
你接过提灯，把老人往车门边推了一把。[r]
“我只坐一站。”他一只脚踩上踏板，又回头交代，“灯芯拧半圈就够。”[r]
小姑娘伸出两只手，终于把他拽进了车厢。[l]
@er
@hudDialog show=0
@objectiveHint text="右键方块举灯发车。离开信号点超过 32 格会错过发车。"
@end

*ride
@eval exp="onBoard = 1"
@hudDialog show=1
你踏上最后一节车厢。老人把一只小铜哨搁进你掌心。[r]
“替我吹个发车哨。她每次都要等我把灯晃三下才肯坐好。”[r]
窗边的小姑娘往旁边挪了挪，给你腾出半张座位。[l]
@er
@hudDialog show=0
@objectiveHint text="右键方块吹响发车哨。离开信号点超过 32 格会错过发车。"
@end

*depart
@hudDialog show=1
@if exp="onBoard == 1"
铜哨一响，车厢轻轻一顿。窗外的灯晃了两短一长。[r]
“他说什么？”你问。[r]
“明早见。”小姑娘用指尖在雾蒙蒙的车窗上，给那点灯光描了个圈。[l]
@objectiveHint text="结局 · 远行。白桦站的灯一路跟着你，直到列车转过山弯。"
@else
你照着老人的样子，把灯晃了两短一长。[r]
车窗上起了雾。两只手，一大一小，在玻璃上擦出一块圆圆的空地。[r]
直到最后一盏尾灯消失，那两只手都还在向你挥动。[l]
@objectiveHint text="结局 · 值夜。灯芯只拧了半圈，足够亮到天明。"
@endif
@er
@hudDialog show=0
@end

*lost
@hudDialog show=1
你回头找那盏信号灯。雪幕里只剩下一点红，越来越小。[r]
没有收到发车信号，司机把车倒回了上一站。[r]
风停了一瞬。铁轨又响了两短一长，等着谁来回答。[l]
@er
@hudDialog show=0
@objectiveHint text="结局 · 误点。你离信号点太远，没能及时发出信号。"
@end
