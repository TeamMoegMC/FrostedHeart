*signal
@objectiveHint text="听完来电后，交互一次确认收到。"
@eval exp="frequency = 87"
@hudDialog show=1
雪原呼叫营地，收到请回答。[l]
@er
@objectiveReturn
*answer
@eval exp="global.lastFrequency = frequency"
@hudDialog show=1
营地收到。请保持联络。[l]
@er
@objectiveComplete
