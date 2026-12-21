*listen
@eval exp="frequency = 87"
@objectiveHint text="右键一次方块，向北线回电。"
@hudDialog show=1
这里是北线七号站。能听见吗？[l]
@er
@hudDialog show=0
@objectiveReturn

*reply
@eval exp="global.snowlineFrequency = frequency"
@flag name=snowline_answered
@objectiveHint text="下一步：等五秒、移动超过三格、与方块交互，任选两项解锁巡查。"
@objectiveComplete

*check
@objectiveHint text="从这里再走出八格，寻找埋在雪里的电缆。"
@objectiveReturn

*note
@objectiveHint text="耳机里传来敲击声。继续走，离开本阶段起点超过八格。"
@objectiveResume

*walk
@script
let logbook = {channel: global.snowlineFrequency, pulses: [1, 2, 1]}
let total = 0
for (let i = 0; i < 3; i++) {
  total += logbook.pulses[i]
}
global.snowlinePulses = total
@endscript
@flag name=snowline_found
@objectiveComplete

*stay
@eval exp="global.snowlineRoute = 'stay'"
@fullScreenDialog show=1
你守在接收机旁，每隔十秒报一次方位。[l]
@er
天快亮时，门外终于响起同样节奏的敲门声。[l]
@er
@fullScreenDialog show=0
@objectiveHint text="结局 · 守灯人"
@objectiveComplete

*go
@eval exp="global.snowlineRoute = 'go'"
@fullScreenDialog show=1
你把提灯举过头顶。雪坡下，有人也亮起了一盏灯。[l]
@er
@fullScreenDialog show=0
@objectiveHint text="结局 · 雪中相迎"
@objectiveComplete
